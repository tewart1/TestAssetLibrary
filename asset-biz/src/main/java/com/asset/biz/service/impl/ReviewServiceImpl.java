package com.asset.biz.service.impl;

import com.asset.biz.bo.PageBO;
import com.asset.biz.bo.RequirementBO;
import com.asset.biz.bo.ReviewOverviewBO;
import com.asset.biz.bo.ReviewRecordBO;
import com.asset.biz.bo.ReviewReportBO;
import com.asset.biz.bo.TestCaseDraftBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.common.PageQuery;
import com.asset.biz.common.StreamX;
import com.asset.biz.hash.DraftFingerprintCalculator;
import com.asset.biz.param.ReviewSubmitParam;
import com.asset.biz.service.DocumentService;
import com.asset.biz.service.ReviewReportService;
import com.asset.biz.service.ReviewService;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentVersionEntity;
import com.asset.dao.entity.RequirementExtractionEntity;
import com.asset.dao.entity.RequirementItemEntity;
import com.asset.dao.entity.TestCaseDraftEntity;
import com.asset.dao.entity.TestCaseReviewRecordEntity;
import com.asset.dao.entity.TestCaseReviewReportEntity;
import com.asset.dao.mapper.DocumentVersionMapper;
import com.asset.dao.mapper.RequirementExtractionMapper;
import com.asset.dao.mapper.RequirementItemMapper;
import com.asset.dao.mapper.TestCaseDraftMapper;
import com.asset.dao.mapper.TestCaseReviewRecordMapper;
import com.asset.dao.mapper.TestCaseReviewReportMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 1.4 人工审核实现。审核提交是纯确定性 Workflow：程序门禁 + 记录，无模型参与。
 *
 * <p>门禁三条（缺一拒绝提交）：
 * 1. 报告未过期：最新评审报告 SUCCESS 且指纹与当前草稿集一致——防止基于旧报告做发布决定；
 * 2. 覆盖完整：每条需求至少保留一条未驳回用例——驳回该需求全部用例必须先重新生成；
 * 3. 追溯健全：每条用例的 requirement_seq 指向当前存活需求——重跑提取后断裂的草稿不得过审。
 *
 * <p>评审报告的 findings 不作为硬门禁：报告是参考，是否带着问题发布由人决定（PRD：人工确认）。
 */
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

    private static final Logger log = LoggerFactory.getLogger(ReviewServiceImpl.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> ACTIONS = Set.of("ACCEPT", "EDITED", "REJECTED");

    private final DocumentVersionMapper versionMapper;
    private final DocumentService documentService;
    private final RequirementItemMapper requirementItemMapper;
    private final RequirementExtractionMapper requirementExtractionMapper;
    private final TestCaseDraftMapper draftMapper;
    private final TestCaseReviewReportMapper reportMapper;
    private final TestCaseReviewRecordMapper recordMapper;
    private final ReviewReportService reviewReportService;
    private final CurrentUserProvider currentUser;

    /**
     * 审核页聚合视图：草稿当前页 + 最新评审报告 + 最新审核记录。
     *
     * <p>指纹与提交门禁依赖全量草稿，因此查询仍取全量后再内存切页；分页只作用于出参展示。
     *
     * @param versionId 文档版本 id
     * @param page      分页参数（继承分页基类）
     */
    @Override
    public ReviewOverviewBO getOverview(Long versionId, PageQuery page) {
        // Service 复核分页参数，不完全依赖上层校验
        page.check();
        DocumentVersionEntity version = validateVersion(versionId);
        List<TestCaseDraftBO> drafts = StreamX.of(draftMapper.selectByVersionId(versionId))
                .map(this::draftToBO)
                .toList();
        if (drafts.isEmpty()) {
            log.info("查询审核视图：草稿为空 versionId={}（尚未生成测试用例）pageNum={} pageSize={}",
                    versionId, page.getPageNum(), page.getPageSize());
        }
        String fingerprint = DraftFingerprintCalculator.fingerprintOf(drafts);
        TestCaseReviewRecordEntity record = recordMapper.selectLatestByVersionId(versionId);
        // 报告只查一次：getLatestReport 返回的 BO 自带 status / 指纹，过期判定与展示复用同一份
        ReviewReportBO report = reviewReportService.getLatestReport(versionId);
        boolean upToDate = report != null
                && TestCaseReviewReportEntity.STATUS_SUCCESS.equals(report.getStatus())
                && fingerprint.equals(report.getDraftFingerprint());
        return ReviewOverviewBO.builder()
                .versionId(versionId)
                .draftFingerprint(fingerprint)
                .drafts(pageOf(drafts, page))
                .report(report)
                .reportUpToDate(upToDate)
                .latestReview(record == null ? null : toRecordBO(record))
                .build();
    }

    /**
     * 全量草稿内存切页：越界页返回空列表而非异常。
     */
    private PageBO<TestCaseDraftBO> pageOf(List<TestCaseDraftBO> drafts, PageQuery page) {
        int from = Math.min(page.offset(), drafts.size());
        int to = Math.min(from + page.getPageSize(), drafts.size());
        return PageBO.<TestCaseDraftBO>builder()
                .total((long) drafts.size())
                .pageNum(page.getPageNum())
                .pageSize(page.getPageSize())
                .records(new ArrayList<>(drafts.subList(from, to)))
                .build();
    }

    @Override
    public ReviewRecordBO submit(Long versionId, ReviewSubmitParam param) {
        validateVersion(versionId);
        validateParam(param);

        List<TestCaseDraftEntity> draftEntities = draftMapper.selectByVersionId(versionId);
        if (draftEntities.isEmpty()) {
            throw new BizException(ErrorCodes.CASE_DRAFT_NOT_GENERATED,
                    "尚未生成测试用例草稿，无可审核内容");
        }
        List<TestCaseDraftBO> drafts = draftEntities.stream().map(this::draftToBO).toList();
        String fingerprint = DraftFingerprintCalculator.fingerprintOf(drafts);

        // ---- 门禁 1：报告未过期 ----
        TestCaseReviewReportEntity report = reportMapper.selectLatestByVersionId(versionId);
        if (report == null || !TestCaseReviewReportEntity.STATUS_SUCCESS.equals(report.getStatus())
                || !fingerprint.equals(report.getDraftFingerprint())) {
            throw new BizException(ErrorCodes.REVIEW_REPORT_OUTDATED,
                    "评审报告缺失或已过期（草稿与报告不一致），请重新评估后再提交审核");
        }

        // ---- 逐条决定合法性：caseSeq 存在、action 枚举、驳回必填意见 ----
        Map<Integer, TestCaseDraftBO> caseBySeq = drafts.stream()
                .collect(Collectors.toMap(TestCaseDraftBO::getSeq, Function.identity()));
        Map<Integer, ReviewSubmitParam.CaseDecision> decisionBySeq = param.getCaseDecisions() == null
                ? Map.of() : param.getCaseDecisions().stream()
                .collect(Collectors.toMap(ReviewSubmitParam.CaseDecision::getCaseSeq, Function.identity()));
        for (ReviewSubmitParam.CaseDecision decision : decisionBySeq.values()) {
            if (!caseBySeq.containsKey(decision.getCaseSeq())) {
                throw new BizException(ErrorCodes.REVIEW_SUBMIT_INVALID,
                        "逐条决定引用不存在的用例 C" + decision.getCaseSeq());
            }
            if (!ACTIONS.contains(decision.getAction())) {
                throw new BizException(ErrorCodes.REVIEW_SUBMIT_INVALID,
                        "用例 C" + decision.getCaseSeq() + " 决定 action 非法：" + decision.getAction());
            }
            if ("REJECTED".equals(decision.getAction())
                    && (decision.getComment() == null || decision.getComment().isBlank())) {
                throw new BizException(ErrorCodes.REVIEW_SUBMIT_INVALID,
                        "驳回用例 C" + decision.getCaseSeq() + " 必须填写意见");
            }
        }

        // ---- 门禁 2/3：覆盖完整 + 追溯健全 ----
        RequirementExtractionEntity latest = requirementExtractionMapper.selectLatestByVersionId(versionId);
        if (!RequirementExtractionEntity.STATUS_SUCCESS.equals(latest == null ? null : latest.getStatus())) {
            throw new BizException(ErrorCodes.REQUIREMENT_NOT_EXTRACTED,
                    "当前需求提取状态异常，草稿的追溯已失效，请重新提取并生成");
        }
        List<RequirementBO> requirements = requirementItemMapper.selectByVersionId(versionId).stream()
                .map(this::requirementToBO)
                .toList();
        Set<Integer> requirementSeqs = requirements.stream()
                .map(RequirementBO::getSeq).collect(Collectors.toSet());

        Map<Integer, List<TestCaseDraftBO>> casesByRequirement = drafts.stream()
                .collect(Collectors.groupingBy(TestCaseDraftBO::getRequirementSeq));
        List<Integer> brokenTrace = drafts.stream()
                .filter(d -> !requirementSeqs.contains(d.getRequirementSeq()))
                .map(TestCaseDraftBO::getSeq)
                .toList();
        if (!brokenTrace.isEmpty()) {
            throw new BizException(ErrorCodes.REVIEW_SUBMIT_INVALID,
                    "以下用例关联的需求已不存在，追溯断裂：" + brokenTrace.stream()
                            .map(seq -> "C" + seq).collect(Collectors.joining("、")));
        }

        List<Integer> uncovered = new ArrayList<>();
        for (RequirementBO requirement : requirements) {
            List<TestCaseDraftBO> requirementCases = casesByRequirement.get(requirement.getSeq());
            if (requirementCases == null || requirementCases.isEmpty()) {
                uncovered.add(requirement.getSeq());
                continue;
            }
            boolean anyAccepted = requirementCases.stream().anyMatch(c -> {
                ReviewSubmitParam.CaseDecision decision = decisionBySeq.get(c.getSeq());
                return decision == null || !"REJECTED".equals(decision.getAction());
            });
            if (!anyAccepted) {
                uncovered.add(requirement.getSeq());
            }
        }
        if (!uncovered.isEmpty()) {
            throw new BizException(ErrorCodes.REVIEW_SUBMIT_INVALID,
                    "以下需求的用例被全部驳回，须保留至少一条或重新生成：" + uncovered.stream()
                            .map(seq -> "R" + seq).collect(Collectors.joining("、")));
        }

        // ---- 落审核记录（只增不改）----
        TestCaseReviewRecordEntity record = new TestCaseReviewRecordEntity();
        record.setDocumentVersionId(versionId);
        record.setDraftFingerprint(fingerprint);
        record.setDecision(param.getDecision());
        record.setComment(param.getComment());
        record.setCaseDecisions(writeJson(decisionBySeq.values().stream().toList()));
        record.setCreateBy(currentUser.getUserId());
        recordMapper.insert(record);
        log.info("审核记录落库 versionId={} decision={} cases={} fingerprint={}",
                versionId, record.getDecision(), decisionBySeq.size(), fingerprint);
        // 回读而非直接转 BO：create_time 由 DB 默认值生成，insert 后内存实体上为 null
        return toRecordBO(recordMapper.selectLatestByVersionId(versionId));
    }

    private DocumentVersionEntity validateVersion(Long versionId) {
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }
        if (version.getVersionNo() != 1) {
            throw new BizException(ErrorCodes.REVIEW_REPORT_VERSION_UNSUPPORTED,
                    "v" + version.getVersionNo() + " 属需求变更维护流程，尚未实现；当前仅支持 v1 人工审核");
        }
        documentService.getActiveOrThrow(version.getDocumentId());
        return version;
    }

    private void validateParam(ReviewSubmitParam param) {
        if (param == null || param.getDecision() == null) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "decision 不能为空");
        }
        if (!TestCaseReviewRecordEntity.DECISION_APPROVED.equals(param.getDecision())
                && !TestCaseReviewRecordEntity.DECISION_REJECTED.equals(param.getDecision())) {
            throw new BizException(ErrorCodes.PARAM_INVALID,
                    "decision 非法：" + param.getDecision() + "（应为 APPROVED / REJECTED）");
        }
        if (TestCaseReviewRecordEntity.DECISION_REJECTED.equals(param.getDecision())
                && (param.getComment() == null || param.getComment().isBlank())) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "整体驳回（REJECTED）必须填写意见");
        }
    }

    private ReviewRecordBO toRecordBO(TestCaseReviewRecordEntity record) {
        List<ReviewRecordBO.CaseDecisionBO> decisions = new ArrayList<>();
        if (record.getCaseDecisions() != null) {
            decisions = parseDecisions(record.getCaseDecisions());
        }
        return ReviewRecordBO.builder()
                .id(record.getId())
                .versionId(record.getDocumentVersionId())
                .decision(record.getDecision())
                .comment(record.getComment())
                .caseDecisions(decisions)
                .reviewerId(record.getCreateBy())
                .submitTime(record.getCreateTime())
                .build();
    }

    private List<ReviewRecordBO.CaseDecisionBO> parseDecisions(String json) {
        try {
            List<ReviewSubmitParam.CaseDecision> decisions =
                    JSON.readValue(json, new TypeReference<List<ReviewSubmitParam.CaseDecision>>() {
                    });
            return decisions.stream()
                    .map(d -> ReviewRecordBO.CaseDecisionBO.builder()
                            .caseSeq(d.getCaseSeq())
                            .action(d.getAction())
                            .comment(d.getComment())
                            .build())
                    .toList();
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "审核记录序列化失败：" + e.getMessage());
        }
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
                .build();
    }

    private List<String> parseStringList(String json) {
        try {
            return JSON.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException | NullPointerException e) {
            return List.of();
        }
    }
}
