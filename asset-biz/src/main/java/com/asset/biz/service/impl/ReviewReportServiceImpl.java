package com.asset.biz.service.impl;

import com.asset.biz.ai.AiReviewCase;
import com.asset.biz.ai.AiReviewClient;
import com.asset.biz.ai.AiReviewReport;
import com.asset.biz.ai.AiReviewResult;
import com.asset.biz.bo.RequirementBO;
import com.asset.biz.bo.ReviewReportBO;
import com.asset.biz.bo.TestCaseDraftBO;
import com.asset.biz.bo.UncertaintyBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.hash.DraftFingerprintCalculator;
import com.asset.biz.parser.DocumentParser;
import com.asset.biz.service.DocumentService;
import com.asset.biz.service.ReviewReportService;
import com.asset.biz.tos.TosUtil;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentVersionEntity;
import com.asset.dao.entity.RequirementExtractionEntity;
import com.asset.dao.entity.RequirementItemEntity;
import com.asset.dao.entity.TestCaseDraftEntity;
import com.asset.dao.entity.TestCaseReviewReportEntity;
import com.asset.dao.mapper.DocumentVersionMapper;
import com.asset.dao.mapper.RequirementExtractionMapper;
import com.asset.dao.mapper.RequirementItemMapper;
import com.asset.dao.mapper.TestCaseDraftMapper;
import com.asset.dao.mapper.TestCaseReviewReportMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 1.4 评审编排实现：前置校验 → 读需求与草稿 → TOS 取原文 → 调 Review Agent →
 * Java 复核 → 落报告执行记录（只增不改，失败也落 FAILED）。
 *
 * <p>证据子串闸门只在 Python 侧做（review_agent._evidence_supported，转义等价匹配）；
 * Java 复核聚焦引用存在性与覆盖完整性——报告是参考性产物而非数据本体，
 * 其核心幻觉风险（批评不存在的用例 / 漏评需求）由本类 verify 拦截。
 */
@Service
@RequiredArgsConstructor
public class ReviewReportServiceImpl implements ReviewReportService {

    private static final Logger log = LoggerFactory.getLogger(ReviewReportServiceImpl.class);
    private static final Set<String> OVERALLS = Set.of("PASS", "PASS_WITH_CONCERNS", "NEEDS_REWORK");
    private static final Set<String> SEVERITIES = Set.of("HIGH", "MEDIUM", "LOW");
    private static final Set<String> ISSUE_TYPES = Set.of(
            "NO_TRACE", "STEP_NOT_EXECUTABLE", "EXPECTED_NOT_VERIFIABLE",
            "DUPLICATED", "PRIORITY_SUSPECT", "RISK_MISSING", "COVERAGE_GAP");
    private static final Set<String> UNCERTAINTY_TYPES = Set.of("MISSING", "AMBIGUOUS", "CONFLICT");

    /** 落库与网络同一序列化形态（snake_case），报告 JSON 可原样回读 */
    private static final ObjectMapper WIRE = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final DocumentVersionMapper versionMapper;
    private final DocumentService documentService;
    private final TosUtil tosUtil;
    private final Map<String, DocumentParser> parsers;
    private final RequirementItemMapper requirementItemMapper;
    private final RequirementExtractionMapper requirementExtractionMapper;
    private final TestCaseDraftMapper draftMapper;
    private final AiReviewClient aiReviewClient;
    private final TestCaseReviewReportMapper reportMapper;
    private final CurrentUserProvider currentUser;

    @Override
    public ReviewReportBO review(Long versionId) {
        long start = System.currentTimeMillis();
        // 前置校验在 try 之外：不合法请求不落 FAILED 执行记录
        DocumentVersionEntity version = validateVersion(versionId);
        List<RequirementBO> requirements = loadRequirements(versionId);
        List<TestCaseDraftEntity> draftEntities = draftMapper.selectByVersionId(versionId);
        if (draftEntities.isEmpty()) {
            throw new BizException(ErrorCodes.CASE_DRAFT_NOT_GENERATED,
                    "尚未生成测试用例草稿，请先完成 1.3 用例生成再评审");
        }
        List<TestCaseDraftBO> drafts = draftEntities.stream().map(this::draftToBO).toList();
        String fingerprint = DraftFingerprintCalculator.fingerprintOf(drafts);
        try {
            // TOS 取原件 → 复用 1.1 解析策略 → NBSP 清洗（与 1.2 送提取前同一形态，
            // 保证 Python 重切块与需求条目的行号 / 块 id 契约成立）
            String text = loadText(version);
            AiReviewResult result = aiReviewClient.review(versionId, version.getFileType(), text, requirements, toAiCases(drafts));
            verify(result, requirements, drafts);
            TestCaseReviewReportEntity record = successRecord(
                    versionId, fingerprint, result, System.currentTimeMillis() - start);
            reportMapper.insert(record);
            log.info("评审成功 versionId={} overall={} findings={} toolSteps={} durationMs={}",
                    versionId, record.getOverall(), record.getFindingCount(),
                    record.getToolStepCount(), record.getDurationMs());
            // 回读而非直接转 BO：create_time 由 DB 默认值生成，insert 后内存实体上为 null
            return toBO(reportMapper.selectLatestByVersionId(versionId));
        } catch (RuntimeException e) {
            recordFailure(versionId, fingerprint, e.getMessage(), System.currentTimeMillis() - start);
            throw e;
        }
    }

    @Override
    public ReviewReportBO getLatestReport(Long versionId) {
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }
        return toBO(reportMapper.selectLatestByVersionId(versionId));
    }

    /** 前置校验并返回版本实体（一次加载复用后续步骤）；与 1.3 生成入口同一套版本门槛 */
    private DocumentVersionEntity validateVersion(Long versionId) {
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }
        if (version.getVersionNo() != 1) {
            throw new BizException(ErrorCodes.REVIEW_REPORT_VERSION_UNSUPPORTED,
                    "v" + version.getVersionNo() + " 属需求变更维护流程，尚未实现；当前仅支持 v1 评审测试用例");
        }
        documentService.getActiveOrThrow(version.getDocumentId());
        return version;
    }

    /** 加载当前生效需求条目；要求最近一次提取成功，与 1.3 生成入口同一道门槛 */
    private List<RequirementBO> loadRequirements(Long versionId) {
        RequirementExtractionEntity latest = requirementExtractionMapper.selectLatestByVersionId(versionId);
        if (!RequirementExtractionEntity.STATUS_SUCCESS.equals(latest == null ? null : latest.getStatus())) {
            throw new BizException(ErrorCodes.REQUIREMENT_NOT_EXTRACTED,
                    "请先完成需求提取并成功后再评审测试用例");
        }
        return requirementItemMapper.selectByVersionId(versionId).stream()
                .map(this::requirementToBO)
                .toList();
    }

    /** TOS 取原件并复用解析策略得纯文本；NBSP 清洗与 1.2 同一理由（模型不可见） */
    private String loadText(DocumentVersionEntity version) {
        byte[] content = tosUtil.getBytes(version.getTosKey());
        DocumentParser parser = parsers.get(version.getFileType());
        if (parser == null) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "缺少解析器：" + version.getFileType());
        }
        return parser.parse(content).replace('\u00A0', ' ');
    }

    /** 落库前复核：结论 / 严重度 / 问题类型枚举，覆盖完整性，findings 与风险项引用存在性 */
    private void verify(AiReviewResult result, List<RequirementBO> requirements, List<TestCaseDraftBO> drafts) {
        AiReviewReport report = result.getReport();
        if (report == null || report.getCoverage() == null) {
            throw invalid("返回缺少 report / coverage");
        }
        if (!OVERALLS.contains(report.getOverall())) {
            throw invalid("overall 非法：" + report.getOverall());
        }
        Set<Integer> requirementSeqs = requirements.stream()
                .map(RequirementBO::getSeq).collect(Collectors.toSet());
        Set<Integer> caseSeqs = drafts.stream()
                .map(TestCaseDraftBO::getSeq).collect(Collectors.toSet());
        Set<Integer> covered = new HashSet<>();
        for (int i = 0; i < report.getCoverage().size(); i++) {
            AiReviewReport.ReviewCoverage coverage = report.getCoverage().get(i);
            if (coverage.getRequirementSeq() == null || !requirementSeqs.contains(coverage.getRequirementSeq())) {
                throw invalid("coverage[" + i + "] 引用不存在的需求：" + coverage.getRequirementSeq());
            }
            if (!covered.add(coverage.getRequirementSeq())) {
                throw invalid("coverage 中需求 R" + coverage.getRequirementSeq() + " 重复出现");
            }
            if (coverage.getCaseSeqs() != null) {
                for (Integer caseSeq : coverage.getCaseSeqs()) {
                    if (!caseSeqs.contains(caseSeq)) {
                        throw invalid("coverage 引用不存在的用例 C" + caseSeq);
                    }
                }
            }
        }
        Set<Integer> missing = new HashSet<>(requirementSeqs);
        missing.removeAll(covered);
        if (!missing.isEmpty()) {
            throw invalid("覆盖检查失败，未评审的需求：" + missing.stream().sorted().toList());
        }
        verifyFindings(report.getFindings(), requirementSeqs, caseSeqs);
        verifyUncertaintyRisks(report.getUncertaintyRisks(), requirements, caseSeqs);
    }

    private void verifyFindings(List<AiReviewReport.ReviewFinding> findings,
                                Set<Integer> requirementSeqs, Set<Integer> caseSeqs) {
        if (findings == null) {
            return;
        }
        for (int i = 0; i < findings.size(); i++) {
            AiReviewReport.ReviewFinding finding = findings.get(i);
            boolean hasCase = finding.getCaseSeq() != null;
            boolean hasRequirement = finding.getRequirementSeq() != null;
            if (hasCase == hasRequirement) {
                throw invalid("findings[" + i + "] 必须且只能提供 case_seq 或 requirement_seq 之一");
            }
            if (hasCase && !caseSeqs.contains(finding.getCaseSeq())) {
                throw invalid("findings[" + i + "] 引用不存在的用例 C" + finding.getCaseSeq());
            }
            if (hasRequirement && !requirementSeqs.contains(finding.getRequirementSeq())) {
                throw invalid("findings[" + i + "] 引用不存在的需求 R" + finding.getRequirementSeq());
            }
            if (!SEVERITIES.contains(finding.getSeverity())) {
                throw invalid("findings[" + i + "] severity 非法：" + finding.getSeverity());
            }
            if (!ISSUE_TYPES.contains(finding.getIssueType())) {
                throw invalid("findings[" + i + "] issue_type 非法：" + finding.getIssueType());
            }
        }
    }

    private void verifyUncertaintyRisks(List<AiReviewReport.ReviewUncertaintyRisk> risks,
                                        List<RequirementBO> requirements, Set<Integer> caseSeqs) {
        if (risks == null) {
            return;
        }
        Map<Integer, RequirementBO> bySeq = requirements.stream()
                .collect(Collectors.toMap(RequirementBO::getSeq, Function.identity()));
        for (int i = 0; i < risks.size(); i++) {
            AiReviewReport.ReviewUncertaintyRisk risk = risks.get(i);
            RequirementBO requirement = risk.getRequirementSeq() == null
                    ? null : bySeq.get(risk.getRequirementSeq());
            if (requirement == null) {
                throw invalid("uncertainty_risks[" + i + "] 引用不存在的需求：" + risk.getRequirementSeq());
            }
            if (!UNCERTAINTY_TYPES.contains(risk.getType())) {
                throw invalid("uncertainty_risks[" + i + "] type 非法：" + risk.getType());
            }
            boolean typeMatches = requirement.getUncertainties() != null
                    && requirement.getUncertainties().stream().anyMatch(u -> risk.getType().equals(u.getType()));
            if (!typeMatches) {
                throw invalid("uncertainty_risks[" + i + "] 的需求 R" + risk.getRequirementSeq()
                        + " 不存在类型为 " + risk.getType() + " 的不确定性");
            }
            if (risk.getAffectedCaseSeqs() != null) {
                for (Integer caseSeq : risk.getAffectedCaseSeqs()) {
                    if (!caseSeqs.contains(caseSeq)) {
                        throw invalid("uncertainty_risks[" + i + "] 引用不存在的用例 C" + caseSeq);
                    }
                }
            }
        }
    }

    private TestCaseReviewReportEntity successRecord(Long versionId,
                                                     String fingerprint,
                                                     AiReviewResult result,
                                                     long durationMs) {
        AiReviewReport report = result.getReport();
        int highCount = report.getFindings() == null ? 0 : (int) report.getFindings().stream()
                .filter(f -> "HIGH".equals(f.getSeverity())).count();
        TestCaseReviewReportEntity record = new TestCaseReviewReportEntity();
        record.setDocumentVersionId(versionId);
        record.setStatus(TestCaseReviewReportEntity.STATUS_SUCCESS);
        record.setDraftFingerprint(fingerprint);
        record.setOverall(report.getOverall());
        record.setReportJson(writeJson(report));
        record.setModel(result.getModel());
        record.setPromptVersion(result.getPromptVersion());
        record.setToolStepCount(result.getToolStepCount());
        record.setFindingCount(report.getFindings() == null ? 0 : report.getFindings().size());
        record.setHighFindingCount(highCount);
        record.setDurationMs(durationMs);
        record.setCreateBy(currentUser.getUserId());
        return record;
    }

    /** 失败记录落库自身失败时只记日志，不掩盖原始异常 */
    private void recordFailure(Long versionId, String fingerprint, String message, long durationMs) {
        try {
            TestCaseReviewReportEntity record = new TestCaseReviewReportEntity();
            record.setDocumentVersionId(versionId);
            record.setStatus(TestCaseReviewReportEntity.STATUS_FAILED);
            record.setDraftFingerprint(fingerprint);
            record.setErrorMessage(message == null ? "未知错误"
                    : message.substring(0, Math.min(message.length(), 1000)));
            record.setDurationMs(durationMs);
            record.setCreateBy(currentUser.getUserId());
            reportMapper.insert(record);
        } catch (RuntimeException e) {
            log.error("评审失败执行记录落库失败 versionId={}", versionId, e);
        }
    }

    private BizException invalid(String reason) {
        return new BizException(ErrorCodes.REVIEW_REPORT_RESULT_INVALID, "评审报告复核失败：" + reason);
    }

    /** Entity → 报告 BO；report_json 反序列化回结构化字段 */
    private ReviewReportBO toBO(TestCaseReviewReportEntity record) {
        if (record == null) {
            return ReviewReportBO.builder().build();
        }
        ReviewReportBO.ReviewReportBOBuilder builder = ReviewReportBO.builder()
                .versionId(record.getDocumentVersionId())
                .status(record.getStatus())
                .draftFingerprint(record.getDraftFingerprint())
                .overall(record.getOverall())
                .model(record.getModel())
                .promptVersion(record.getPromptVersion())
                .toolStepCount(record.getToolStepCount())
                .findingCount(record.getFindingCount())
                .highFindingCount(record.getHighFindingCount())
                .errorMessage(record.getErrorMessage())
                .durationMs(record.getDurationMs())
                .reportTime(record.getCreateTime());
        AiReviewReport report = readReport(record.getReportJson());
        if (report != null) {
            builder.coverage(report.getCoverage() == null ? List.of() : report.getCoverage().stream()
                            .map(c -> ReviewReportBO.ReviewCoverageBO.builder()
                                    .requirementSeq(c.getRequirementSeq())
                                    .caseSeqs(c.getCaseSeqs())
                                    .caseTypes(c.getCaseTypes())
                                    .gap(c.getGap())
                                    .build())
                            .toList())
                    .findings(report.getFindings() == null ? List.of() : report.getFindings().stream()
                            .map(f -> ReviewReportBO.ReviewFindingBO.builder()
                                    .requirementSeq(f.getRequirementSeq())
                                    .caseSeq(f.getCaseSeq())
                                    .issueType(f.getIssueType())
                                    .severity(f.getSeverity())
                                    .evidenceQuote(f.getEvidenceQuote())
                                    .suggestion(f.getSuggestion())
                                    .build())
                            .toList())
                    .uncertaintyRisks(report.getUncertaintyRisks() == null ? List.of()
                            : report.getUncertaintyRisks().stream()
                            .map(r -> ReviewReportBO.ReviewUncertaintyRiskBO.builder()
                                    .requirementSeq(r.getRequirementSeq())
                                    .type(r.getType())
                                    .quote(r.getQuote())
                                    .affectedCaseSeqs(r.getAffectedCaseSeqs())
                                    .build())
                            .toList())
                    .uncheckedItems(report.getUncheckedItems() == null ? List.of() : report.getUncheckedItems());
        }
        return builder.build();
    }

    private AiReviewReport readReport(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return WIRE.readValue(json, AiReviewReport.class);
        } catch (JsonProcessingException e) {
            // 报告 JSON 坏数据降级为只展示执行摘要，查询接口不可用比报错更糟
            log.warn("评审报告 JSON 反序列化失败，降级为摘要展示", e);
            return null;
        }
    }

    private String writeJson(Object value) {
        try {
            return WIRE.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "评审报告序列化失败：" + e.getMessage());
        }
    }

    /** 草稿 BO → asset-ai 契约 DTO（时间等内部字段不外发） */
    private List<AiReviewCase> toAiCases(List<TestCaseDraftBO> drafts) {
        List<AiReviewCase> cases = new ArrayList<>();
        for (TestCaseDraftBO draft : drafts) {
            AiReviewCase item = new AiReviewCase();
            item.setSeq(draft.getSeq());
            item.setTitle(draft.getTitle());
            item.setPreconditions(draft.getPreconditions() == null ? List.of() : draft.getPreconditions());
            item.setSteps(draft.getSteps() == null ? List.of() : draft.getSteps());
            item.setExpectedResult(draft.getExpectedResult());
            item.setPriority(draft.getPriority());
            item.setCaseType(draft.getCaseType());
            item.setRiskPoints(draft.getRiskPoints() == null ? List.of() : draft.getRiskPoints());
            item.setRequirementSeq(draft.getRequirementSeq());
            item.setRequirementTitle(draft.getRequirementTitle());
            cases.add(item);
        }
        return cases;
    }

    private TestCaseDraftBO draftToBO(TestCaseDraftEntity entity) {
        return TestCaseDraftBO.builder()
                .seq(entity.getSeq())
                .title(entity.getTitle())
                .preconditions(parseStringList(entity.getPreconditions()))
                .steps(parseStringList(entity.getSteps()))
                .expectedResult(entity.getExpectedResult())
                .priority(entity.getPriority())
                .caseType(entity.getCaseType())
                .riskPoints(parseStringList(entity.getRiskPoints()))
                .requirementSeq(entity.getRequirementSeq())
                .requirementTitle(entity.getRequirementTitle())
                .requirementQuote(entity.getRequirementQuote())
                .requirementBlockId(entity.getRequirementBlockId())
                .createTime(entity.getCreateTime())
                .updateTime(entity.getUpdateTime())
                .build();
    }

    private RequirementBO requirementToBO(RequirementItemEntity entity) {
        return RequirementBO.builder()
                .seq(entity.getSeq())
                .title(entity.getTitle())
                .blockId(entity.getBlockId())
                .headingPath(parseStringList(entity.getHeadingPath()))
                .lineStart(entity.getLineStart())
                .lineEnd(entity.getLineEnd())
                .sourceQuote(entity.getSourceQuote())
                .businessRules(parseStringList(entity.getBusinessRules()))
                .uncertainties(parseUncertainties(entity.getUncertainties()))
                .build();
    }

    private List<UncertaintyBO> parseUncertainties(String json) {
        try {
            return JSON.readValue(json, new TypeReference<List<UncertaintyBO>>() {
            });
        } catch (JsonProcessingException | NullPointerException e) {
            return List.of();
        }
    }

    private List<String> parseStringList(String json) {
        try {
            return JSON.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException | NullPointerException e) {
            return List.of();
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
}
