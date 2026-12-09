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
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 测试用例草稿服务实现：前置校验 → 读需求和测试规范 → 调 asset-ai 生成 → Java 复核 → 事务替换草稿。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TestCaseDraftServiceImpl implements TestCaseDraftService {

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

    /**
     * 同步生成测试用例草稿：验证并加载需求与测试规范 → 调 asset-ai 生成 → 复核 → 事务替换草稿。
     *
     * @param versionId   文档版本 id
     * @param testSkillId 测试规范 id
     * @return 生成结果（执行摘要 + 全量草稿）
     */
    @Override
    public TestCaseGenerationResultBO generate(Long versionId, Long testSkillId) {
        long start = System.currentTimeMillis();

        // 验证并加载需求
        List<RequirementBO> requirements = validateAndLoadRequirements(versionId);
        // 验证并加载测试规范（含已解析的提示词内容；不存在或未启用由 TestSkillService 统一抛错）
        TestSkillBO skill = testSkillService.getActiveByIdOrThrow(testSkillId);
        if (skill == null) {
            throw new BizException(ErrorCodes.TEST_SKILL_NOT_FOUND, "测试规范不存在或未启用：" + testSkillId);
        }

        try {
            // 调用 AI 服务
            AiTestCaseGenerationResult aiResult = aiGenerateCasesClient.generate(versionId, requirements, skill);
            // 对 AI 服务返回结果进行校验
            verify(aiResult, requirements);
            // 将 AI 服务返回结果转换为 Entity
            List<TestCaseDraftEntity> drafts = toEntities(aiResult, requirements, versionId);
            // 将草稿保存到数据库
            TestCaseGenerationEntity record = successRecord(versionId, skill, aiResult, drafts.size(), start);
            transactionTemplate.executeWithoutResult(tx -> {
                draftMapper.deleteByVersionId(versionId);
                if (!drafts.isEmpty()) {
                    draftMapper.insertBatch(drafts);
                }
                generationMapper.insert(record);
            });
            log.info("用例草稿生成成功 versionId={} cases={} durationMs={}",
                    versionId, record.getCaseCount(), record.getDurationMs());
            return toBO(versionId, record, BeanUtilX.mapList(drafts, TestCaseDraftBO::new, this::fillDraftBO));
        } catch (RuntimeException e) {
            recordFailure(versionId, skill, e.getMessage(), System.currentTimeMillis() - start);
            throw e;
        }
    }

    /**
     * 查询当前生效草稿 + 最近一次生成执行摘要。
     *
     * @param versionId 文档版本 id
     * @return 生成结果（执行摘要 + 全量草稿）
     */
    @Override
    public TestCaseGenerationResultBO getDrafts(Long versionId) {
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }

        List<TestCaseDraftBO> drafts = BeanUtilX.mapList(draftMapper.selectByVersionId(versionId),
                TestCaseDraftBO::new, this::fillDraftBO);
        return toBO(versionId, generationMapper.selectLatestByVersionId(versionId), drafts);
    }

    /**
     * 分页查询当前生效草稿 + 最近一次生成执行摘要。
     *
     * @param versionId 文档版本 id
     * @param page      分页参数
     * @return 执行摘要 + 当前页草稿
     */
    @Override
    public TestCaseDraftPageBO pageDrafts(Long versionId, PageQuery page) {
        // Service 复核分页参数，不完全依赖上层校验
        String check = page.check();
        if (StringUtils.hasText(check)) {
            throw new BizException(ErrorCodes.PARAM_INVALID, check);
        }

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
        List<TestCaseDraftBO> records = BeanUtilX.mapList(draftMapper.selectPageByVersionId(param),
                TestCaseDraftBO::new, this::fillDraftBO);

        PageBO<TestCaseDraftBO> pageBO = new PageBO<>(total, page.getPageNum(), page.getPageSize(), records);
        return toPageBO(versionId, generationMapper.selectLatestByVersionId(versionId), pageBO);
    }

    /**
     * 人工审核阶段单条草稿编辑；只更新可编辑字段。
     *
     * @param versionId 文档版本 id
     * @param seq       用例序号
     * @param param     编辑入参
     * @return 编辑后的草稿 BO
     */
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
        log.info("编辑用例草稿成功 versionId={} seq={}", versionId, seq);

        TestCaseDraftEntity updated = draftMapper.selectByVersionId(versionId).stream()
                .filter(d -> seq.equals(d.getSeq()))
                .findFirst()
                .orElse(existing);
        return BeanUtilX.map(updated, TestCaseDraftBO::new, this::fillDraftBO);
    }

    /**
     * 编辑字段校验：与生成复核同一套规则（标题 / 步骤 / 预期结果 / 枚举）。
     *
     * @param param 编辑入参
     */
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

    /**
     * 前置校验并加载当前版本成功提取的需求条目。
     *
     * @param versionId 文档版本 id
     * @return 需求条目列表
     */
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
        return BeanUtilX.mapList(requirementItemMapper.selectByVersionId(versionId), RequirementBO::new,
                this::fillRequirementBO);
    }

    /**
     * 需求条目 BO 差异字段补充：JSON 列反序列化为列表字段，供生成接口入参与标题追踪。
     *
     * @param entity 需求条目实体
     * @param bo     需求条目 BO
     */
    private void fillRequirementBO(RequirementItemEntity entity, RequirementBO bo) {
        bo.setHeadingPath(parseStringList(entity.getHeadingPath()));
        bo.setBusinessRules(parseStringList(entity.getBusinessRules()));
        bo.setUncertainties(parseUncertainties(entity.getUncertainties()));
    }

    /**
     * 不确定性 JSON 反序列化；坏数据时降级为空列表，避免查询接口不可用。
     *
     * @param json 不确定性 JSON 字符串
     * @return 不确定性列表
     */
    private List<UncertaintyBO> parseUncertainties(String json) {
        try {
            return JSON.readValue(json, new TypeReference<List<UncertaintyBO>>() {
            });
        } catch (JsonProcessingException | NullPointerException e) {
            return List.of();
        }
    }

    /**
     * AI 返回复核：结构、字段范围、需求引用、覆盖完整性。
     *
     * @param result       AI 生成结果
     * @param requirements 当前版本的需求条目
     */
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

    /**
     * 构造用例生成结果复核失败异常。
     *
     * @param reason 失败原因
     * @return 业务异常
     */
    private BizException invalid(String reason) {
        return new BizException(ErrorCodes.CASE_GENERATION_RESULT_INVALID, "用例生成结果复核失败：" + reason);
    }

    /**
     * AI Draft → 落库 Entity；需求标题 / 引文 / block_id 由已存需求快照填写。
     *
     * @param result       AI 生成结果
     * @param requirements 当前版本的需求条目
     * @param versionId    文档版本 id
     * @return 待落库草稿实体列表
     */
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

    /**
     * 填充成功执行记录，包含测试规范版本、模型和生成用例数。
     *
     * @param versionId 文档版本 id
     * @param skill     使用的测试规范
     * @param result    AI 生成结果
     * @param caseCount 生成用例数
     * @param start     计时起点（毫秒）
     * @return 执行记录实体
     */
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

    /**
     * 落失败执行记录；不触碰草稿表，保证上一版草稿保留。
     *
     * @param versionId  文档版本 id
     * @param skill      使用的测试规范（前置校验失败时可能为 null）
     * @param error      失败原因
     * @param durationMs 耗时毫秒
     */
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

    /**
     * 错误信息截断，避免执行记录字段溢出。
     *
     * @param value 原始信息
     * @param max   最大长度
     * @return 截断后的信息
     */
    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    /**
     * List<String> 序列化为 JSON 字符串，空值按空数组处理。
     *
     * @param list 字符串列表
     * @return JSON 字符串
     */
    private String toJson(List<String> list) {
        try {
            return JSON.writeValueAsString(list == null ? List.of() : list);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "用例草稿字段序列化失败");
        }
    }

    /**
     * 执行记录 + 草稿列表组装为查询 / 生成返回对象。
     *
     * @param versionId 文档版本 id
     * @param record    最近一次执行记录（可能为 null）
     * @param drafts   草稿列表
     * @return 生成结果 BO
     */
    private TestCaseGenerationResultBO toBO(Long versionId,
                                            TestCaseGenerationEntity record,
                                            List<TestCaseDraftBO> drafts) {
        TestCaseGenerationResultBO bo = BeanUtilX.map(record, TestCaseGenerationResultBO::new,
                (s, t) -> t.setGenerationTime(s.getCreateTime()));
        if (bo == null) {
            bo = new TestCaseGenerationResultBO();
        }
        bo.setVersionId(versionId);
        bo.setDrafts(drafts);
        return bo;
    }

    /**
     * 分页版 Entity → BO：执行记录摘要同名拷贝 + 差异字段手动补。
     *
     * @param versionId 文档版本 id
     * @param record    最近一次执行记录（可能为 null）
     * @param page      当前页草稿
     * @return 分页结果 BO
     */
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

    /**
     * 草稿 Entity → BO 差异字段补充：反序列化 JSON 列表字段。
     *
     * @param entity 草稿实体
     * @param bo     草稿 BO
     */
    private void fillDraftBO(TestCaseDraftEntity entity, TestCaseDraftBO bo) {
        bo.setPreconditions(parseStringList(entity.getPreconditions()));
        bo.setSteps(parseStringList(entity.getSteps()));
        bo.setRiskPoints(parseStringList(entity.getRiskPoints()));
    }

    /**
     * JSON 字符串数组反序列化；坏数据时返回空列表。
     *
     * @param json JSON 字符串
     * @return 字符串列表
     */
    private List<String> parseStringList(String json) {
        try {
            return JSON.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException | NullPointerException e) {
            return List.of();
        }
    }
}
