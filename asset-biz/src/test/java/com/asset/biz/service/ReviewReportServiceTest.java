package com.asset.biz.service;

import com.asset.biz.ai.AiReviewClient;
import com.asset.biz.ai.AiReviewReport;
import com.asset.biz.ai.AiReviewResult;
import com.asset.biz.bo.ReviewReportBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.parser.DocumentParser;
import com.asset.biz.service.impl.ReviewReportServiceImpl;
import com.asset.biz.tos.TosUtil;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentEntity;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 1.4 评审编排业务正确性：门槛校验、Java 复核（引用存在性 / 覆盖完整性）、
 * 报告落库（SUCCESS 含指纹与统计）、失败落 FAILED 记录。
 */
class ReviewReportServiceTest {

    private static final Long VERSION_ID = 500L;
    private static final Long DOCUMENT_ID = 10L;

    private DocumentVersionMapper versionMapper;
    private com.asset.biz.service.DocumentService documentService;
    private TosUtil tosUtil;
    private DocumentParser parser;
    private RequirementItemMapper requirementItemMapper;
    private RequirementExtractionMapper requirementExtractionMapper;
    private TestCaseDraftMapper draftMapper;
    private AiReviewClient aiReviewClient;
    private TestCaseReviewReportMapper reportMapper;
    private ReviewReportService service;

    @BeforeEach
    void setUp() {
        versionMapper = mock(DocumentVersionMapper.class);
        documentService = mock(DocumentService.class);
        tosUtil = mock(TosUtil.class);
        parser = mock(DocumentParser.class);
        requirementItemMapper = mock(RequirementItemMapper.class);
        requirementExtractionMapper = mock(RequirementExtractionMapper.class);
        draftMapper = mock(TestCaseDraftMapper.class);
        aiReviewClient = mock(AiReviewClient.class);
        reportMapper = mock(TestCaseReviewReportMapper.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.getUserId()).thenReturn(1L);
        when(documentService.getActiveOrThrow(DOCUMENT_ID)).thenReturn(new DocumentEntity());
        service = new ReviewReportServiceImpl(versionMapper, documentService, tosUtil,
                Map.of("md", parser), requirementItemMapper, requirementExtractionMapper,
                draftMapper, aiReviewClient, reportMapper, currentUser);
    }

    private DocumentVersionEntity version(int versionNo) {
        DocumentVersionEntity v = new DocumentVersionEntity();
        v.setId(VERSION_ID);
        v.setDocumentId(DOCUMENT_ID);
        v.setVersionNo(versionNo);
        v.setFileType("md");
        v.setTosKey("1/10/1");
        return v;
    }

    private void stubExtractionSuccess() {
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
        item.setBusinessRules("[]");
        item.setUncertainties("[{\"type\":\"AMBIGUOUS\",\"description\":\"快\",\"quote\":\"尽量快\"}]");
        when(requirementItemMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of(item));
    }

    private void stubDrafts() {
        TestCaseDraftEntity draft = new TestCaseDraftEntity();
        draft.setDocumentVersionId(VERSION_ID);
        draft.setSeq(1);
        draft.setTitle("密码错误提示账号或密码错误");
        draft.setPreconditions("[\"已打开登录页\"]");
        draft.setSteps("[\"输入错误密码\",\"点击登录\"]");
        draft.setExpectedResult("提示账号或密码错误");
        draft.setPriority("P1");
        draft.setCaseType("异常");
        draft.setRiskPoints("[]");
        draft.setRequirementSeq(1);
        draft.setRequirementTitle("登录失败提示");
        draft.setRequirementQuote("用户名或密码错误时提示「账号或密码错误」。");
        draft.setRequirementBlockId("B1");
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of(draft));
        when(tosUtil.getBytes("1/10/1")).thenReturn("原文".getBytes(StandardCharsets.UTF_8));
        when(parser.parse(any())).thenReturn("# 登录\n\n用户名或密码错误时提示「账号或密码错误」。");
    }

    private AiReviewResult validAiResult() {
        AiReviewReport report = new AiReviewReport();
        report.setOverall("PASS_WITH_CONCERNS");
        AiReviewReport.ReviewCoverage coverage = new AiReviewReport.ReviewCoverage();
        coverage.setRequirementSeq(1);
        coverage.setCaseSeqs(List.of(1));
        coverage.setCaseTypes(List.of("异常"));
        report.setCoverage(List.of(coverage));
        AiReviewReport.ReviewFinding finding = new AiReviewReport.ReviewFinding();
        finding.setCaseSeq(1);
        finding.setIssueType("EXPECTED_NOT_VERIFIABLE");
        finding.setSeverity("HIGH");
        finding.setEvidenceQuote("提示账号或密码错误");
        finding.setSuggestion("明确错误码");
        report.setFindings(List.of(finding));
        AiReviewReport.ReviewUncertaintyRisk risk = new AiReviewReport.ReviewUncertaintyRisk();
        risk.setRequirementSeq(1);
        risk.setType("AMBIGUOUS");
        risk.setQuote("尽量快");
        risk.setAffectedCaseSeqs(List.of(1));
        report.setUncertaintyRisks(List.of(risk));
        report.setUncheckedItems(List.of());

        AiReviewResult result = new AiReviewResult();
        result.setVersionId(VERSION_ID);
        result.setModel("test-model");
        result.setPromptVersion(1);
        result.setToolStepCount(2);
        result.setReport(report);
        return result;
    }

    @Test
    @DisplayName("成功：落 SUCCESS 记录，含指纹 / 统计 / 报告 JSON")
    void successInsertsRecord() {
        stubExtractionSuccess();
        stubDrafts();
        when(aiReviewClient.review(anyLong(), anyString(), anyString(), any(), any()))
                .thenReturn(validAiResult());
        // insert 后服务会回读最新记录（拿 DB 生成的 create_time），令 selectLatest 回放 insert 实体
        AtomicReference<TestCaseReviewReportEntity> inserted = new AtomicReference<>();
        doAnswer(inv -> { inserted.set(inv.getArgument(0)); return 1; }).when(reportMapper).insert(any());
        when(reportMapper.selectLatestByVersionId(VERSION_ID)).thenAnswer(inv -> inserted.get());

        ReviewReportBO bo = service.review(VERSION_ID);

        ArgumentCaptor<TestCaseReviewReportEntity> record =
                ArgumentCaptor.forClass(TestCaseReviewReportEntity.class);
        verify(reportMapper).insert(record.capture());
        assertEquals("SUCCESS", record.getValue().getStatus());
        assertEquals("PASS_WITH_CONCERNS", record.getValue().getOverall());
        assertNotNull(record.getValue().getDraftFingerprint());
        assertEquals(64, record.getValue().getDraftFingerprint().length());
        assertEquals(1, record.getValue().getFindingCount());
        assertEquals(1, record.getValue().getHighFindingCount());
        assertEquals(2, record.getValue().getToolStepCount());
        assertTrue(record.getValue().getReportJson().contains("PASS_WITH_CONCERNS"));
        assertEquals("SUCCESS", bo.getStatus());
        assertEquals("PASS_WITH_CONCERNS", bo.getOverall());
        assertEquals(1, bo.getFindings().size());
        assertEquals(1, bo.getUncertaintyRisks().size());
    }

    @Test
    @DisplayName("v≥2 明确拒绝，不触达 AI 与报告表")
    void versionTwoRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(2));

        BizException e = assertThrows(BizException.class, () -> service.review(VERSION_ID));
        assertEquals(ErrorCodes.REVIEW_REPORT_VERSION_UNSUPPORTED, e.getCode());
        verifyNoInteractions(aiReviewClient, reportMapper);
    }

    @Test
    @DisplayName("需求未提取成功拒绝")
    void requirementNotExtractedRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(requirementExtractionMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);

        BizException e = assertThrows(BizException.class, () -> service.review(VERSION_ID));
        assertEquals(ErrorCodes.REQUIREMENT_NOT_EXTRACTED, e.getCode());
        verifyNoInteractions(aiReviewClient, reportMapper);
    }

    @Test
    @DisplayName("无草稿拒绝：评审无意义")
    void noDraftsRejected() {
        stubExtractionSuccess();
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of());

        BizException e = assertThrows(BizException.class, () -> service.review(VERSION_ID));
        assertEquals(ErrorCodes.CASE_DRAFT_NOT_GENERATED, e.getCode());
        verifyNoInteractions(aiReviewClient, reportMapper);
    }

    @Test
    @DisplayName("AI 失败：落 FAILED 记录，原异常上抛")
    void aiFailureRecordsFailed() {
        stubExtractionSuccess();
        stubDrafts();
        when(aiReviewClient.review(anyLong(), anyString(), anyString(), any(), any()))
                .thenThrow(new BizException(ErrorCodes.REVIEW_REPORT_FAILED, "Agent 轮次耗尽"));

        BizException e = assertThrows(BizException.class, () -> service.review(VERSION_ID));
        assertEquals(ErrorCodes.REVIEW_REPORT_FAILED, e.getCode());
        ArgumentCaptor<TestCaseReviewReportEntity> record =
                ArgumentCaptor.forClass(TestCaseReviewReportEntity.class);
        verify(reportMapper).insert(record.capture());
        assertEquals("FAILED", record.getValue().getStatus());
        assertTrue(record.getValue().getErrorMessage().contains("轮次耗尽"));
        assertNotNull(record.getValue().getDraftFingerprint());
    }

    @Test
    @DisplayName("Java 复核：报告引用不存在的需求 → REVIEW_REPORT_RESULT_INVALID + FAILED 记录")
    void hallucinatedCoverageRejected() {
        stubExtractionSuccess();
        stubDrafts();
        AiReviewResult result = validAiResult();
        result.getReport().getCoverage().get(0).setRequirementSeq(99);
        when(aiReviewClient.review(anyLong(), anyString(), anyString(), any(), any()))
                .thenReturn(result);

        BizException e = assertThrows(BizException.class, () -> service.review(VERSION_ID));
        assertEquals(ErrorCodes.REVIEW_REPORT_RESULT_INVALID, e.getCode());
        ArgumentCaptor<TestCaseReviewReportEntity> record =
                ArgumentCaptor.forClass(TestCaseReviewReportEntity.class);
        verify(reportMapper).insert(record.capture());
        assertEquals("FAILED", record.getValue().getStatus());
    }

    @Test
    @DisplayName("Java 复核：findings 引用不存在的用例 → 拒绝")
    void hallucinatedFindingRejected() {
        stubExtractionSuccess();
        stubDrafts();
        AiReviewResult result = validAiResult();
        result.getReport().getFindings().get(0).setCaseSeq(99);
        when(aiReviewClient.review(anyLong(), anyString(), anyString(), any(), any()))
                .thenReturn(result);

        BizException e = assertThrows(BizException.class, () -> service.review(VERSION_ID));
        assertEquals(ErrorCodes.REVIEW_REPORT_RESULT_INVALID, e.getCode());
    }

    @Test
    @DisplayName("Java 复核：风险项类型与需求不确定性对不上 → 拒绝")
    void riskTypeMismatchRejected() {
        stubExtractionSuccess();
        stubDrafts();
        AiReviewResult result = validAiResult();
        result.getReport().getUncertaintyRisks().get(0).setType("CONFLICT");
        when(aiReviewClient.review(anyLong(), anyString(), anyString(), any(), any()))
                .thenReturn(result);

        BizException e = assertThrows(BizException.class, () -> service.review(VERSION_ID));
        assertEquals(ErrorCodes.REVIEW_REPORT_RESULT_INVALID, e.getCode());
    }

    @Test
    @DisplayName("查询：从未评审 → status 为 null")
    void getLatestReportNeverReviewed() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(reportMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);

        ReviewReportBO bo = service.getLatestReport(VERSION_ID);
        assertEquals(null, bo.getStatus());
    }
}
