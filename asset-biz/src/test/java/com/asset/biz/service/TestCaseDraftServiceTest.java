package com.asset.biz.service;

import com.asset.biz.ai.AiGenerateCasesClient;
import com.asset.biz.ai.AiTestCaseDraft;
import com.asset.biz.ai.AiTestCaseGenerationResult;
import com.asset.biz.bo.TestCaseDraftPageBO;
import com.asset.biz.bo.TestCaseGenerationResultBO;
import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.bo.TestSkillBO.TestSkillContent;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.common.PageQuery;
import com.asset.biz.service.impl.TestCaseDraftServiceImpl;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentEntity;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 1.3 编排业务正确性：v1 门槛、active 测试规范、需求成功后生成、
 * Java 复核、事务整版本替换、失败保留旧草稿。
 */
class TestCaseDraftServiceTest {

    private static final Long VERSION_ID = 500L;
    private static final Long DOCUMENT_ID = 10L;
    private static final Long TEST_SKILL_ID = 700L;

    private DocumentVersionMapper versionMapper;
    private DocumentService documentService;
    private RequirementItemMapper requirementItemMapper;
    private RequirementExtractionMapper requirementExtractionMapper;
    private TestSkillService testSkillService;
    private AiGenerateCasesClient aiClient;
    private TestCaseDraftMapper draftMapper;
    private TestCaseGenerationMapper generationMapper;
    private TestCaseDraftService service;

    @BeforeEach
    void setUp() {
        versionMapper = mock(DocumentVersionMapper.class);
        documentService = mock(DocumentService.class);
        requirementItemMapper = mock(RequirementItemMapper.class);
        requirementExtractionMapper = mock(RequirementExtractionMapper.class);
        testSkillService = mock(TestSkillService.class);
        aiClient = mock(AiGenerateCasesClient.class);
        draftMapper = mock(TestCaseDraftMapper.class);
        generationMapper = mock(TestCaseGenerationMapper.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.getUserId()).thenReturn(1L);
        when(documentService.getActiveOrThrow(DOCUMENT_ID)).thenReturn(new DocumentEntity());
        TransactionTemplate tx = new TransactionTemplate(mock(PlatformTransactionManager.class));
        service = new TestCaseDraftServiceImpl(versionMapper, documentService, requirementItemMapper,
                requirementExtractionMapper, testSkillService, aiClient,
                draftMapper, generationMapper, currentUser, tx);
    }

    private DocumentVersionEntity version(int versionNo) {
        DocumentVersionEntity v = new DocumentVersionEntity();
        v.setId(VERSION_ID);
        v.setDocumentId(DOCUMENT_ID);
        v.setVersionNo(versionNo);
        return v;
    }

    private void stubSuccessRequirements() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        RequirementExtractionEntity ext = new RequirementExtractionEntity();
        ext.setStatus(RequirementExtractionEntity.STATUS_SUCCESS);
        when(requirementExtractionMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(ext);

        RequirementItemEntity item = new RequirementItemEntity();
        item.setSeq(1);
        item.setTitle("登录失败提示");
        item.setBlockId("B1");
        item.setHeadingPath("[\"登录\"]");
        item.setLineStart(1);
        item.setLineEnd(3);
        item.setSourceQuote("用户名或密码错误时提示「账号或密码错误」。");
        item.setBusinessRules("[\"用户名或密码错误时提示「账号或密码错误」\"]");
        item.setUncertainties("[]");
        when(requirementItemMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of(item));
    }

    private TestSkillBO skill() {
        TestSkillContent content = TestSkillContent.builder()
                .prompt("自定义提示词")
                .build();
        return TestSkillBO.builder()
                .id(TEST_SKILL_ID)
                .name("默认测试规范")
                .status("ACTIVE")
                .versionNo(1)
                .content(content)
                .build();
    }

    private void stubSkill() {
        when(testSkillService.getActiveByIdOrThrow(TEST_SKILL_ID)).thenReturn(skill());
    }

    private AiTestCaseGenerationResult validAiResult() {
        AiTestCaseDraft draft = new AiTestCaseDraft();
        draft.setSeq(1);
        draft.setTitle("密码错误提示账号或密码错误");
        draft.setPreconditions(List.of());
        draft.setSteps(List.of("输入错误密码"));
        draft.setExpectedResult("提示账号或密码错误");
        draft.setPriority("P1");
        draft.setCaseType("异常");
        draft.setRiskPoints(List.of());
        draft.setRequirementSeq(1);
        draft.setRequirementTitle("登录失败提示");

        AiTestCaseGenerationResult result = new AiTestCaseGenerationResult();
        result.setVersionId(VERSION_ID);
        result.setModel("test-model");
        result.setPromptVersion(1);
        result.setCases(List.of(draft));
        return result;
    }

    @Test
    @DisplayName("成功：事务内先删旧草稿，再插新草稿，追加 SUCCESS 记录")
    void successReplacesDraft() {
        stubSuccessRequirements();
        stubSkill();
        when(aiClient.generate(anyLong(), anyList(), any())).thenReturn(validAiResult());

        TestCaseGenerationResultBO bo = service.generate(VERSION_ID, TEST_SKILL_ID);

        InOrder order = inOrder(draftMapper, generationMapper);
        order.verify(draftMapper).deleteByVersionId(VERSION_ID);
        order.verify(draftMapper).insertBatch(anyList());
        order.verify(generationMapper).insert(any(TestCaseGenerationEntity.class));

        ArgumentCaptor<TestCaseGenerationEntity> record =
                ArgumentCaptor.forClass(TestCaseGenerationEntity.class);
        verify(generationMapper).insert(record.capture());
        assertEquals("SUCCESS", record.getValue().getStatus());
        assertEquals(1, record.getValue().getCaseCount());
        assertEquals("SUCCESS", bo.getStatus());
        assertEquals(1, bo.getDrafts().size());
    }

    @Test
    @DisplayName("v≥2 明确拒绝，不触达 AI 与草稿表")
    void versionTwoRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(2));

        BizException e = assertThrows(BizException.class, () -> service.generate(VERSION_ID, TEST_SKILL_ID));
        assertEquals(ErrorCodes.CASE_GENERATION_VERSION_UNSUPPORTED, e.getCode());
        verifyNoInteractions(aiClient, draftMapper, generationMapper);
    }

    @Test
    @DisplayName("无 active 测试规范拒绝")
    void noActiveSkillRejected() {
        stubSuccessRequirements();
        when(testSkillService.getActiveByIdOrThrow(TEST_SKILL_ID))
                .thenThrow(new BizException(ErrorCodes.TEST_SKILL_NOT_FOUND, "没有可用的测试规范"));

        BizException e = assertThrows(BizException.class, () -> service.generate(VERSION_ID, TEST_SKILL_ID));
        assertEquals(ErrorCodes.TEST_SKILL_NOT_FOUND, e.getCode());
        verifyNoInteractions(aiClient, draftMapper, generationMapper);
    }

    @Test
    @DisplayName("需求未提取成功拒绝")
    void requirementNotExtractedRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(requirementExtractionMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);

        BizException e = assertThrows(BizException.class, () -> service.generate(VERSION_ID, TEST_SKILL_ID));
        assertEquals(ErrorCodes.REQUIREMENT_NOT_EXTRACTED, e.getCode());
        verifyNoInteractions(aiClient, draftMapper, generationMapper);
    }

    @Test
    @DisplayName("AI 失败：不删旧草稿，落 FAILED 记录，原异常上抛")
    void aiFailureKeepsPreviousDrafts() {
        stubSuccessRequirements();
        stubSkill();
        when(aiClient.generate(anyLong(), anyList(), any()))
                .thenThrow(new BizException(ErrorCodes.CASE_GENERATION_FAILED, "生成失败"));

        BizException e = assertThrows(BizException.class, () -> service.generate(VERSION_ID, TEST_SKILL_ID));
        assertEquals(ErrorCodes.CASE_GENERATION_FAILED, e.getCode());
        verify(draftMapper, never()).deleteByVersionId(anyLong());
        verify(draftMapper, never()).insertBatch(anyList());
        ArgumentCaptor<TestCaseGenerationEntity> record =
                ArgumentCaptor.forClass(TestCaseGenerationEntity.class);
        verify(generationMapper).insert(record.capture());
        assertEquals("FAILED", record.getValue().getStatus());
        assertTrue(record.getValue().getErrorMessage().contains("生成失败"));
    }

    @Test
    @DisplayName("Java 复核：关联需求不存在 → CASE_GENERATION_RESULT_INVALID")
    void invalidResultRejected() {
        stubSuccessRequirements();
        stubSkill();
        AiTestCaseGenerationResult result = validAiResult();
        result.getCases().get(0).setRequirementSeq(99);
        when(aiClient.generate(anyLong(), anyList(), any())).thenReturn(result);

        BizException e = assertThrows(BizException.class, () -> service.generate(VERSION_ID, TEST_SKILL_ID));
        assertEquals(ErrorCodes.CASE_GENERATION_RESULT_INVALID, e.getCode());
        verify(draftMapper, never()).deleteByVersionId(anyLong());
        verify(generationMapper).insert(any(TestCaseGenerationEntity.class));
    }

    @Test
    @DisplayName("查询：从未生成 → status 为 null、草稿为空")
    void getDraftsNeverGenerated() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of());
        when(generationMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);

        TestCaseGenerationResultBO bo = service.getDrafts(VERSION_ID);
        assertNull(bo.getStatus());
        assertTrue(bo.getDrafts().isEmpty());
    }

    // ---------- 分页查询 ----------

    @Test
    @DisplayName("分页：对象参数传递 offset/pageSize，返回摘要 + 当前页")
    void pageDraftsReturnsCurrentPage() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        TestCaseGenerationEntity record = new TestCaseGenerationEntity();
        record.setStatus(TestCaseGenerationEntity.STATUS_SUCCESS);
        record.setCaseCount(7);
        record.setCreateTime(java.time.LocalDateTime.of(2026, 1, 1, 10, 0));
        when(generationMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(record);
        when(draftMapper.countByVersionId(any(TestCaseDraftPageParam.class))).thenReturn(7L);
        when(draftMapper.selectPageByVersionId(any(TestCaseDraftPageParam.class)))
                .thenReturn(List.of(storedDraft()));

        PageQuery page = new PageQuery();
        page.setPageNum(3);
        page.setPageSize(3);
        TestCaseDraftPageBO bo = service.pageDrafts(VERSION_ID, page);

        // 对象参数携带正确的分页信息（offset = (3-1)*3）
        ArgumentCaptor<TestCaseDraftPageParam> param =
                ArgumentCaptor.forClass(TestCaseDraftPageParam.class);
        verify(draftMapper).selectPageByVersionId(param.capture());
        assertEquals(VERSION_ID, param.getValue().getDocumentVersionId());
        assertEquals(6, param.getValue().getOffset());
        assertEquals(3, param.getValue().getPageSize());

        assertEquals(VERSION_ID, bo.getVersionId());
        assertEquals("SUCCESS", bo.getStatus());
        assertEquals(7, bo.getCaseCount());
        assertEquals(7L, bo.getPage().getTotal());
        assertEquals(1, bo.getPage().getRecords().size());
        assertEquals(1, bo.getPage().getRecords().get(0).getSeq());
    }

    @Test
    @DisplayName("分页：pageNum 非法 → PARAM_INVALID，不触达草稿表")
    void pageDraftsInvalidPageRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        PageQuery page = new PageQuery();
        page.setPageNum(0);
        page.setPageSize(20);
        BizException e = assertThrows(BizException.class,
                () -> service.pageDrafts(VERSION_ID, page));
        assertEquals(ErrorCodes.PARAM_INVALID, e.getCode());
        verifyNoInteractions(draftMapper);
    }

    // ------------------------------------------------------------------
    // 1.4 单条草稿编辑
    // ------------------------------------------------------------------

    private TestCaseDraftEntity storedDraft() {
        TestCaseDraftEntity draft = new TestCaseDraftEntity();
        draft.setDocumentVersionId(VERSION_ID);
        draft.setSeq(1);
        draft.setTitle("密码错误提示账号或密码错误");
        draft.setPreconditions("[\"已打开登录页\"]");
        draft.setSteps("[\"输入错误密码\"]");
        draft.setExpectedResult("提示账号或密码错误");
        draft.setPriority("P1");
        draft.setCaseType("异常");
        draft.setRiskPoints("[]");
        draft.setRequirementSeq(1);
        draft.setRequirementTitle("登录失败提示");
        draft.setRequirementQuote("用户名或密码错误时提示「账号或密码错误」。");
        draft.setRequirementBlockId("B1");
        return draft;
    }

    private com.asset.biz.param.DraftUpdateParam updateParam() {
        com.asset.biz.param.DraftUpdateParam param = new com.asset.biz.param.DraftUpdateParam();
        param.setTitle("密码错误提示账号或密码错误（修订）");
        param.setPreconditions(List.of("已打开登录页"));
        param.setSteps(List.of("输入错误密码", "点击登录"));
        param.setExpectedResult("提示「账号或密码错误」且错误码为 E1001");
        param.setPriority("P1");
        param.setCaseType("异常");
        param.setRiskPoints(List.of("错误码未约定"));
        return param;
    }

    @Test
    @DisplayName("编辑：更新可编辑字段，需求追溯快照不动")
    void updateDraftEditsFields() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        TestCaseDraftEntity draft = storedDraft();
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of(draft));

        service.updateDraft(VERSION_ID, 1, updateParam());

        org.mockito.ArgumentCaptor<TestCaseDraftEntity> captor =
                org.mockito.ArgumentCaptor.forClass(TestCaseDraftEntity.class);
        verify(draftMapper).updateEditableFields(captor.capture());
        assertEquals("密码错误提示账号或密码错误（修订）", captor.getValue().getTitle());
        assertEquals("提示「账号或密码错误」且错误码为 E1001", captor.getValue().getExpectedResult());
        assertEquals(1, captor.getValue().getRequirementSeq());
        assertEquals("用户名或密码错误时提示「账号或密码错误」。", captor.getValue().getRequirementQuote());
    }

    @Test
    @DisplayName("编辑：用例不存在 → DRAFT_NOT_FOUND")
    void updateDraftNotFound() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of(storedDraft()));

        BizException e = assertThrows(BizException.class,
                () -> service.updateDraft(VERSION_ID, 99, updateParam()));
        assertEquals(ErrorCodes.DRAFT_NOT_FOUND, e.getCode());
    }

    @Test
    @DisplayName("编辑：字段非法（无步骤）→ DRAFT_FIELD_INVALID")
    void updateDraftInvalidFields() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of(storedDraft()));
        com.asset.biz.param.DraftUpdateParam param = updateParam();
        param.setSteps(List.of());

        BizException e = assertThrows(BizException.class,
                () -> service.updateDraft(VERSION_ID, 1, param));
        assertEquals(ErrorCodes.DRAFT_FIELD_INVALID, e.getCode());
        verify(draftMapper, never()).updateEditableFields(any(TestCaseDraftEntity.class));
    }

    @Test
    @DisplayName("编辑：v≥2 明确拒绝")
    void updateDraftVersionTwoRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(2));

        BizException e = assertThrows(BizException.class,
                () -> service.updateDraft(VERSION_ID, 1, updateParam()));
        assertEquals(ErrorCodes.CASE_GENERATION_VERSION_UNSUPPORTED, e.getCode());
    }
}
