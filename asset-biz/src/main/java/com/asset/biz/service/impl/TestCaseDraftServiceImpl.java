package com.asset.biz.service.impl;

import com.asset.biz.ai.AiGenerateCasesClient;
import com.asset.biz.ai.AiTestCaseDraft;
import com.asset.biz.ai.AiTestCaseGenerationResult;
import com.asset.biz.bo.PageBO;
import com.asset.biz.bo.RequirementBO;
import com.asset.biz.bo.TestCaseDraftBO;
import com.asset.biz.bo.TestCaseDraftPageBO;
import com.asset.biz.bo.TestCaseGenerationResultBO;
import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.bo.UncertaintyBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.common.PageQuery;
import com.asset.biz.common.StreamX;
import com.asset.biz.param.DraftUpdateParam;
import com.asset.biz.service.DocumentService;
import com.asset.biz.service.TestCaseDraftService;
import com.asset.biz.service.TestSkillService;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentVersionEntity;
import com.asset.dao.entity.RequirementExtractionEntity;
import com.asset.dao.entity.RequirementItemEntity;
import com.asset.dao.entity.TestCaseDraftEntity;
import com.asset.dao.entity.TestCaseGenerationEntity;
import com.asset.dao.mapper.DocumentVersionMapper;
import com.asset.dao.mapper.RequirementExtractionMapper;
import com.asset.dao.mapper.RequirementItemMapper;
import com.asset.dao.mapper.TestCaseDraftMapper;
import com.asset.dao.mapper.TestCaseGenerationMapper;
import com.asset.dao.param.TestCaseDraftPageParam;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 1.3 编排实现：前置校验 → 读需求和测试规范 → 调 asset-ai 生成 → Java 复核 → 事务替换草稿。
 */
@Service
@RequiredArgsConstructor
public class TestCaseDraftServiceImpl implements TestCaseDraftService {

    private static final Logger log = LoggerFactory.getLogger(TestCaseDraftServiceImpl.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> PRIORITIES = Set.of("P0", "P1", "P2", "P3");
    private static final Set<String> CASE_TYPES = Set.of("正常", "异常", "边界", "回归");

    private final DocumentVersionMapper versionMapper;
    private final DocumentService documentService;
    private final RequirementItemMapper requirementItemMapper;
    private final RequirementExtractionMapper requirementExtractionMapper;
    private final TestSkillService testSkillService;
    private final AiGenerateCasesClient aiGenerateCasesClient;
    private final TestCaseDraftMapper draftMapper;
    private final TestCaseGenerationMapper generationMapper;
    private final CurrentUserProvider currentUser;
    private final TransactionTemplate transactionTemplate;

    @Override
    public TestCaseGenerationResultBO generate(Long versionId, Long testSkillId) {

        long start = System.currentTimeMillis();
        // 验证并加载需求
        List<RequirementBO> requirements = validateAndLoadRequirements(versionId);
        // 验证并加载测试技能（含已解析的提示词内容；不存在或未启用由 TestSkillService 统一抛错）
        TestSkillBO skill = testSkillService.getActiveByIdOrThrow(testSkillId);

        if (skill == null) {
            throw new BizException(ErrorCodes.TEST_SKILL_NOT_FOUND, "测试规范不存在或未启用：" + testSkillId);
        }
        try {
            // 调用ai服务
            AiTestCaseGenerationResult aiResult = aiGenerateCasesClient.generate(versionId, requirements, skill);
            //对ai服务返回结果进行校验
            verify(aiResult, requirements);
            //将ai服务返回结果转换为TestCaseDraftEntity
            List<TestCaseDraftEntity> drafts = toEntities(aiResult, requirements, versionId);
            //将草稿保存到数据库
            TestCaseGenerationEntity record = successRecord(versionId, skill, aiResult, drafts.size(), start);
            transactionTemplate.executeWithoutResult(tx -> {
                draftMapper.deleteByVersionId(versionId);
                if (!drafts.isEmpty()) {
                    draftMapper.insertBatch(drafts);
                }
                generationMapper.insert(record);
            });
            log.info("用例草稿生成成功 versionId={} cases={} durationMs={}",versionId, record.getCaseCount(), record.getDurationMs());
            return toBO(versionId, record, entityDraftBOs(drafts));
        } catch (RuntimeException e) {
            recordFailure(versionId, skill, e.getMessage(), System.currentTimeMillis() - start);
            throw e;
        }
    }

    @Override
    public TestCaseGenerationResultBO getDrafts(Long versionId) {
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }
        List<TestCaseDraftBO> drafts = StreamX.of(draftMapper.selectByVersionId(versionId))
                .map(this::entityToBO)
                .toList();
        return toBO(versionId, generationMapper.selectLatestByVersionId(versionId), drafts);
    }

    @Override
    public TestCaseDraftPageBO pageDrafts(Long versionId, PageQuery page) {
        // Service 复核分页参数，不完全依赖上层校验
        page.check();
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            log.info("分页查询草稿：版本不存在 versionId={} pageNum={} pageSize={}",
                    versionId, page.getPageNum(), page.getPageSize());
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }

        TestCaseDraftPageParam param = new TestCaseDraftPageParam();
        param.setDocumentVersionId(versionId);
        param.setOffset(page.offset());
        param.setPageSize(page.getPageSize());

        long total = draftMapper.countByVersionId(param);
        if (total == 0) {
            log.info("分页查询草稿：无数据 versionId={}（尚未生成）", versionId);
        }
        List<TestCaseDraftBO> records = StreamX.of(draftMapper.selectPageByVersionId(param))
                .map(this::entityToBO)
                .toList();

        PageBO<TestCaseDraftBO> pageBO = PageBO.<TestCaseDraftBO>builder()
                .total(total)
                .pageNum(page.getPageNum())
                .pageSize(page.getPageSize())
                .records(records)
                .build();
        return toPageBO(versionId, generationMapper.selectLatestByVersionId(versionId), pageBO);
    }

    @Override
    public TestCaseDraftBO updateDraft(Long versionId, Integer seq, DraftUpdateParam param) {
        if (seq == null) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "用例 seq 不能为空");
        }
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }
        if (version.getVersionNo() != 1) {
            throw new BizException(ErrorCodes.CASE_GENERATION_VERSION_UNSUPPORTED,
                    "v" + version.getVersionNo() + " 属需求变更维护流程，尚未实现；当前仅支持 v1 编辑草稿");
        }
        documentService.getActiveOrThrow(version.getDocumentId());
        TestCaseDraftEntity existing = draftMapper.selectByVersionId(versionId).stream()
                .filter(d -> seq.equals(d.getSeq()))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCodes.DRAFT_NOT_FOUND,
                        "用例草稿不存在：C" + seq));
        validateDraftFields(param);

        // 只更新可编辑字段；需求追溯快照（requirement_seq/quote/block_id）由生成时锁定，不可改
        existing.setTitle(param.getTitle());
        existing.setPreconditions(toJson(param.getPreconditions()));
        existing.setSteps(toJson(param.getSteps()));
        existing.setExpectedResult(param.getExpectedResult());
        existing.setPriority(param.getPriority());
        existing.setCaseType(param.getCaseType());
        existing.setRiskPoints(toJson(param.getRiskPoints()));
        existing.setUpdateBy(currentUser.getUserId());
        draftMapper.updateEditableFields(existing);
        return entityToBO(draftMapper.selectByVersionId(versionId).stream()
                .filter(d -> seq.equals(d.getSeq()))
                .findFirst()
                .orElse(existing));
    }

    /** 编辑字段校验：与生成复核同一套规则（标题 / 步骤 / 预期结果 / 枚举） */
    private void validateDraftFields(DraftUpdateParam param) {
        if (param == null || param.getTitle() == null || param.getTitle().isBlank()) {
            throw new BizException(ErrorCodes.DRAFT_FIELD_INVALID, "用例标题不能为空");
        }
        if (param.getSteps() == null || param.getSteps().isEmpty()) {
            throw new BizException(ErrorCodes.DRAFT_FIELD_INVALID, "用例步骤不能为空");
        }
        if (param.getExpectedResult() == null || param.getExpectedResult().isBlank()) {
            throw new BizException(ErrorCodes.DRAFT_FIELD_INVALID, "预期结果不能为空");
        }
        if (!PRIORITIES.contains(param.getPriority())) {
            throw new BizException(ErrorCodes.DRAFT_FIELD_INVALID, "priority 非法：" + param.getPriority());
        }
        if (!CASE_TYPES.contains(param.getCaseType())) {
            throw new BizException(ErrorCodes.DRAFT_FIELD_INVALID, "case_type 非法：" + param.getCaseType());
        }
    }

    /** 前置校验并加载当前版本成功提取的需求条目 */
    private List<RequirementBO> validateAndLoadRequirements(Long versionId) {
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }
        if (version.getVersionNo() != 1) {
            throw new BizException(ErrorCodes.CASE_GENERATION_VERSION_UNSUPPORTED,
                    "v" + version.getVersionNo() + " 属需求变更维护流程，尚未实现；当前仅支持 v1 生成测试用例");
        }
        // 文档可以软删除，但版本是不可变资产，不级联删除
        // 文档版本存在 ≠ 文档还存在 做前置校验，如果抛异常就结束当前业务流程
        documentService.getActiveOrThrow(version.getDocumentId());

        RequirementExtractionEntity latest = requirementExtractionMapper.selectLatestByVersionId(versionId);
        if (!RequirementExtractionEntity.STATUS_SUCCESS.equals(latest == null ? null : latest.getStatus())) {
            throw new BizException(ErrorCodes.REQUIREMENT_NOT_EXTRACTED,
                    "请先完成需求提取并成功后再生成测试用例");
        }
        return requirementItemMapper.selectByVersionId(versionId).stream()
                .map(this::entityToRequirementBO)
                .toList();
    }

    /** 需求条目 JSON 列反序列化，供生成接口入参与标题追踪 */
    private RequirementBO entityToRequirementBO(RequirementItemEntity entity) {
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

    /** 不确定性 JSON 反序列化；坏数据时降级为空列表，避免查询接口不可用 */
    private List<UncertaintyBO> parseUncertainties(String json) {
        try {
            return JSON.readValue(json, new TypeReference<List<UncertaintyBO>>() {
            });
        } catch (JsonProcessingException | NullPointerException e) {
            return List.of();
        }
    }

    /** AI 返回复核：结构、字段范围、需求引用、覆盖完整性 */
    private void verify(AiTestCaseGenerationResult result, List<RequirementBO> requirements) {
        if (result.getCases() == null) {
            throw invalid("返回缺少 cases");
        }
        Map<Integer, RequirementBO> bySeq = requirements.stream()
                .collect(Collectors.toMap(RequirementBO::getSeq, Function.identity(), (a, b) -> {
                    throw invalid("需求 seq 重复：" + a.getSeq());
                }));
        Set<Integer> caseSeqs = new HashSet<>();
        Set<Integer> coveredReqSeqs = new HashSet<>();
        for (AiTestCaseDraft draft : result.getCases()) {
            if (draft.getSeq() == null || !caseSeqs.add(draft.getSeq())) {
                throw invalid("用例 seq 缺失或重复：" + draft.getSeq());
            }
            if (draft.getTitle() == null || draft.getTitle().isBlank()) {
                throw invalid("用例 C" + draft.getSeq() + " 标题不能为空");
            }
            if (draft.getPreconditions() == null || draft.getSteps() == null
                    || draft.getSteps().isEmpty() || draft.getExpectedResult() == null
                    || draft.getExpectedResult().isBlank()) {
                throw invalid("用例 C" + draft.getSeq() + " 缺少步骤或预期结果");
            }
            if (!PRIORITIES.contains(draft.getPriority())) {
                throw invalid("用例 C" + draft.getSeq() + " priority 非法：" + draft.getPriority());
            }
            if (!CASE_TYPES.contains(draft.getCaseType())) {
                throw invalid("用例 C" + draft.getSeq() + " case_type 非法：" + draft.getCaseType());
            }
            RequirementBO req = bySeq.get(draft.getRequirementSeq());
            if (req == null) {
                throw invalid("用例 C" + draft.getSeq() + " 关联需求 seq 不存在：" + draft.getRequirementSeq());
            }
            if (!req.getTitle().equals(draft.getRequirementTitle())) {
                throw invalid("用例 C" + draft.getSeq() + " 关联需求标题与需求条目不一致");
            }
            coveredReqSeqs.add(req.getSeq());
        }
        for (RequirementBO req : requirements) {
            if (!coveredReqSeqs.contains(req.getSeq())) {
                throw invalid("需求 R" + req.getSeq() + " 没有对应测试用例草稿");
            }
        }
    }

    /** 构造用例生成结果复核失败异常 */
    private BizException invalid(String reason) {
        return new BizException(ErrorCodes.CASE_GENERATION_RESULT_INVALID, "用例生成结果复核失败：" + reason);
    }

    /** AI Draft → 落库 Entity；需求标题 / 引文 / block_id 由已存需求快照填写 */
    private List<TestCaseDraftEntity> toEntities(AiTestCaseGenerationResult result,
                                                 List<RequirementBO> requirements,
                                                 Long versionId) {
        Map<Integer, RequirementBO> bySeq = requirements.stream()
                .collect(Collectors.toMap(RequirementBO::getSeq, Function.identity()));
        List<TestCaseDraftEntity> entities = new ArrayList<>();
        for (AiTestCaseDraft draft : result.getCases()) {
            RequirementBO req = bySeq.get(draft.getRequirementSeq());
            TestCaseDraftEntity entity = new TestCaseDraftEntity();
            entity.setDocumentVersionId(versionId);
            entity.setSeq(draft.getSeq());
            entity.setTitle(draft.getTitle());
            entity.setPreconditions(toJson(draft.getPreconditions()));
            entity.setSteps(toJson(draft.getSteps()));
            entity.setExpectedResult(draft.getExpectedResult());
            entity.setPriority(draft.getPriority());
            entity.setCaseType(draft.getCaseType());
            entity.setRiskPoints(toJson(draft.getRiskPoints()));
            entity.setRequirementSeq(draft.getRequirementSeq());
            entity.setRequirementTitle(req.getTitle());
            entity.setRequirementQuote(req.getSourceQuote());
            entity.setRequirementBlockId(req.getBlockId());
            entity.setCreateBy(currentUser.getUserId());
            entity.setUpdateBy(currentUser.getUserId());
            entities.add(entity);
        }
        return entities;
    }

    /** 填充成功执行记录，包含测试规范版本、模型和生成用例数 */
    private TestCaseGenerationEntity successRecord(Long versionId,
                                                   TestSkillBO skill,
                                                   AiTestCaseGenerationResult result,
                                                   int caseCount,
                                                   long start) {
        TestCaseGenerationEntity record = new TestCaseGenerationEntity();
        record.setDocumentVersionId(versionId);
        record.setStatus(TestCaseGenerationEntity.STATUS_SUCCESS);
        record.setTestSkillId(skill.getId());
        record.setTestSkillVersion(skill.getVersionNo());
        record.setModel(result.getModel());
        record.setPromptVersion(result.getPromptVersion());
        record.setCaseCount(caseCount);
        record.setDurationMs(System.currentTimeMillis() - start);
        record.setCreateBy(currentUser.getUserId());
        return record;
    }

    /** 落失败执行记录；不触碰草稿表，保证上一版草稿保留 */
    private void recordFailure(Long versionId, TestSkillBO skill, String error, long durationMs) {
        try {
            TestCaseGenerationEntity record = new TestCaseGenerationEntity();
            record.setDocumentVersionId(versionId);
            record.setStatus(TestCaseGenerationEntity.STATUS_FAILED);
            if (skill != null) {
                record.setTestSkillId(skill.getId());
                record.setTestSkillVersion(skill.getVersionNo());
            }
            record.setErrorMessage(truncate(error, 1024));
            record.setDurationMs(durationMs);
            record.setCreateBy(currentUser.getUserId());
            generationMapper.insert(record);
        } catch (RuntimeException e) {
            log.error("用例生成失败执行记录落库失败 versionId={}", versionId, e);
        }
    }

    /** 错误信息截断，避免执行记录字段溢出 */
    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** List<String> 序列化为 JSON 字符串，空值按空数组处理 */
    private String toJson(List<String> list) {
        try {
            return JSON.writeValueAsString(list == null ? List.of() : list);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "用例草稿字段序列化失败");
        }
    }

    /** 执行记录 + 草稿列表组装为查询 / 生成返回对象 */
    private TestCaseGenerationResultBO toBO(Long versionId,
                                            TestCaseGenerationEntity record,
                                            List<TestCaseDraftBO> drafts) {
        return TestCaseGenerationResultBO.builder()
                .versionId(versionId)
                .status(record == null ? null : record.getStatus())
                .testSkillId(record == null ? null : record.getTestSkillId())
                .testSkillVersion(record == null ? null : record.getTestSkillVersion())
                .model(record == null ? null : record.getModel())
                .promptVersion(record == null ? null : record.getPromptVersion())
                .caseCount(record == null ? null : record.getCaseCount())
                .errorMessage(record == null ? null : record.getErrorMessage())
                .durationMs(record == null ? null : record.getDurationMs())
                .generationTime(record == null ? null : record.getCreateTime())
                .drafts(drafts)
                .build();
    }

    /** Entity → BO：执行记录摘要同名拷贝 + 差异字段手动补；分页版 */
    private TestCaseDraftPageBO toPageBO(Long versionId, TestCaseGenerationEntity record, PageBO<TestCaseDraftBO> page) {
        TestCaseDraftPageBO bo = BeanUtilX.map(record, TestCaseDraftPageBO.class);
        if (bo == null) {
            bo = new TestCaseDraftPageBO();
        }
        bo.setVersionId(versionId);
        bo.setPage(page);
        // 同名拷贝覆盖不到的字段：create_time → generationTime
        bo.setGenerationTime(record == null ? null : record.getCreateTime());
        return bo;
    }

    /** 批量 Entity → BO */
    private List<TestCaseDraftBO> entityDraftBOs(List<TestCaseDraftEntity> drafts) {
        return drafts.stream().map(this::entityToBO).toList();
    }

    /** 单条草稿 Entity → BO，并反序列化 JSON 列表字段 */
    private TestCaseDraftBO entityToBO(TestCaseDraftEntity entity) {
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

    /** JSON 字符串数组反序列化；坏数据时返回空列表 */
    private List<String> parseStringList(String json) {
        try {
            return JSON.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException | NullPointerException e) {
            return List.of();
        }
    }
}
