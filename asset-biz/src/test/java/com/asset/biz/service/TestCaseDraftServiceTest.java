package com.asset.biz.service;

import com.asset.biz.ai.AiGenerateCasesClient;
import com.asset.biz.ai.AiTestCaseDraft;
import com.asset.biz.ai.AiTestCaseGenerationResult;
import com.asset.biz.bo.TestCaseGenerationResultBO;
import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.bo.TestSkillBO.TestSkillContent;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.service.impl.TestCaseDraftServiceImpl;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentEntity;
import com.asset.dao.entity.DocumentVersionEntity;
import com.asset.dao.entity.RequirementExtractionEntity;
import com.asset.dao.entity.RequirementItemEntity;
import com.asset.dao.entity.TestCaseDraftEntity;
import com.asset.dao.entity.TestCaseGenerationEntity;
import com.asset.dao.entity.TestSkillEntity;
import com.asset.dao.mapper.DocumentVersionMapper;
import com.asset.dao.mapper.RequirementExtractionMapper;
import com.asset.dao.mapper.RequirementItemMapper;
import com.asset.dao.mapper.TestCaseDraftMapper;
import com.asset.dao.mapper.TestCaseGenerationMapper;
import com.asset.dao.mapper.TestSkillMapper;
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
    private TestSkillMapper testSkillMapper;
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
        testSkillMapper = mock(TestSkillMapper.class);
        aiClient = mock(AiGenerateCasesClient.class);
        draftMapper = mock(TestCaseDraftMapper.class);
        generationMapper = mock(TestCaseGenerationMapper.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.getUserId()).thenReturn(1L);
        when(documentService.getActiveOrThrow(DOCUMENT_ID)).thenReturn(new DocumentEntity());
        TransactionTemplate tx = new TransactionTemplate(mock(PlatformTransactionManager.class));
        service = new TestCaseDraftServiceImpl(versionMapper, documentService, requirementItemMapper,
                requirementExtractionMapper, testSkillService, testSkillMapper, aiClient,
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
        TestSkillBO skill = skill();
        when(testSkillService.getActiveByIdOrThrow(TEST_SKILL_ID)).thenReturn(skill);
        TestSkillEntity entity = new TestSkillEntity();
        entity.setId(skill.getId());
        entity.setVersionNo(skill.getVersionNo());
        when(testSkillMapper.selectActiveById(skill.getId())).thenReturn(entity);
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
}
