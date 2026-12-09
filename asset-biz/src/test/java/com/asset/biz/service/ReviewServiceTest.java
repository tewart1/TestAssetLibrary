package com.asset.biz.service;

import com.asset.biz.bo.ReviewOverviewBO;
import com.asset.biz.bo.ReviewRecordBO;
import com.asset.biz.bo.ReviewReportBO;
import com.asset.biz.bo.TestCaseDraftBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.common.PageQuery;
import com.asset.biz.hash.DraftFingerprintCalculator;
import com.asset.biz.param.ReviewSubmitParam;
import com.asset.biz.service.impl.ReviewServiceImpl;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentEntity;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 1.4 审核提交门禁：报告未过期（指纹一致）、覆盖完整（每需求留一条未驳回用例）、
 * 追溯健全（requirement_seq 指向存活需求）、驳回意见齐全。
 */
class ReviewServiceTest {

    private static final Long VERSION_ID = 500L;
    private static final Long DOCUMENT_ID = 10L;

    private DocumentVersionMapper versionMapper;
    private DocumentService documentService;
    private RequirementItemMapper requirementItemMapper;
    private RequirementExtractionMapper requirementExtractionMapper;
    private TestCaseDraftMapper draftMapper;
    private TestCaseReviewReportMapper reportMapper;
    private TestCaseReviewRecordMapper recordMapper;
    private ReviewReportService reviewReportService;
    private ReviewService service;

    @BeforeEach
    void setUp() {
        versionMapper = mock(DocumentVersionMapper.class);
        documentService = mock(DocumentService.class);
        requirementItemMapper = mock(RequirementItemMapper.class);
        requirementExtractionMapper = mock(RequirementExtractionMapper.class);
        draftMapper = mock(TestCaseDraftMapper.class);
        reportMapper = mock(TestCaseReviewReportMapper.class);
        recordMapper = mock(TestCaseReviewRecordMapper.class);
        reviewReportService = mock(ReviewReportService.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.getUserId()).thenReturn(1L);
        when(documentService.getActiveOrThrow(DOCUMENT_ID)).thenReturn(new DocumentEntity());
        service = new ReviewServiceImpl(versionMapper, documentService, requirementItemMapper,
                requirementExtractionMapper, draftMapper, reportMapper, recordMapper,
                reviewReportService, currentUser);
    }

    private DocumentVersionEntity version(int versionNo) {
        DocumentVersionEntity v = new DocumentVersionEntity();
        v.setId(VERSION_ID);
        v.setDocumentId(DOCUMENT_ID);
        v.setVersionNo(versionNo);
        return v;
    }

    private TestCaseDraftEntity draftEntity(int seq, int requirementSeq) {
        TestCaseDraftEntity draft = new TestCaseDraftEntity();
        draft.setDocumentVersionId(VERSION_ID);
        draft.setSeq(seq);
        draft.setTitle("用例" + seq);
        draft.setPreconditions("[]");
        draft.setSteps("[\"步骤\"]");
        draft.setExpectedResult("预期" + seq);
        draft.setPriority("P1");
        draft.setCaseType("异常");
        draft.setRiskPoints("[]");
        draft.setRequirementSeq(requirementSeq);
        draft.setRequirementTitle("需求" + requirementSeq);
        draft.setRequirementQuote("引文");
        draft.setRequirementBlockId("B1");
        return draft;
    }

    private List<TestCaseDraftEntity> defaultDrafts() {
        return List.of(draftEntity(1, 1), draftEntity(2, 2));
    }

    private String fingerprintOf(List<TestCaseDraftEntity> entities) {
        List<TestCaseDraftBO> bos = new ArrayList<>();
        for (TestCaseDraftEntity entity : entities) {
            bos.add(TestCaseDraftBO.builder()
                    .seq(entity.getSeq())
                    .title(entity.getTitle())
                    .preconditions(List.of())
                    .steps(List.of("步骤"))
                    .expectedResult(entity.getExpectedResult())
                    .priority(entity.getPriority())
                    .caseType(entity.getCaseType())
                    .riskPoints(List.of())
                    .requirementSeq(entity.getRequirementSeq())
                    .requirementTitle(entity.getRequirementTitle())
                    .requirementQuote(entity.getRequirementQuote())
                    .requirementBlockId(entity.getRequirementBlockId())
                    .build());
        }
        return DraftFingerprintCalculator.fingerprintOf(bos);
    }

    private void stubHealthy() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        RequirementExtractionEntity ext = new RequirementExtractionEntity();
        ext.setStatus(RequirementExtractionEntity.STATUS_SUCCESS);
        when(requirementExtractionMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(ext);
        List<TestCaseDraftEntity> drafts = defaultDrafts();
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(drafts);
        stubRequirements(1, 2);
        stubUpToDateReport(drafts);
    }

    private void stubRequirements(int... seqs) {
        List<RequirementItemEntity> items = new ArrayList<>();
        for (int seq : seqs) {
            RequirementItemEntity item = new RequirementItemEntity();
            item.setSeq(seq);
            item.setTitle("需求" + seq);
            items.add(item);
        }
        when(requirementItemMapper.selectByVersionId(VERSION_ID)).thenReturn(items);
    }

    private void stubUpToDateReport(List<TestCaseDraftEntity> drafts) {
        TestCaseReviewReportEntity report = new TestCaseReviewReportEntity();
        report.setStatus(TestCaseReviewReportEntity.STATUS_SUCCESS);
        report.setDraftFingerprint(fingerprintOf(drafts));
        when(reportMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(report);
    }

    /** 聚合视图的报告经 getLatestReport 返回 BO，过期判定直接读 BO 的 status / 指纹 */
    private ReviewReportBO reportBO(String status, String fingerprint) {
        return ReviewReportBO.builder()
                .status(status)
                .draftFingerprint(fingerprint)
                .build();
    }

    private ReviewSubmitParam param(String decision, String comment) {
        ReviewSubmitParam param = new ReviewSubmitParam();
        param.setDecision(decision);
        param.setComment(comment);
        return param;
    }

    private ReviewSubmitParam.CaseDecision decision(int caseSeq, String action, String comment) {
        ReviewSubmitParam.CaseDecision decision = new ReviewSubmitParam.CaseDecision();
        decision.setCaseSeq(caseSeq);
        decision.setAction(action);
        decision.setComment(comment);
        return decision;
    }

    @Test
    @DisplayName("成功提交：APPROVED 落审核记录，含指纹与逐条决定")
    void submitApproved() {
        stubHealthy();
        // insert 后服务会回读最新记录（拿 DB 生成的 create_time），令 selectLatest 回放 insert 实体
        AtomicReference<TestCaseReviewRecordEntity> inserted = new AtomicReference<>();
        doAnswer(inv -> { inserted.set(inv.getArgument(0)); return 1; }).when(recordMapper).insert(any());
        when(recordMapper.selectLatestByVersionId(VERSION_ID)).thenAnswer(inv -> inserted.get());
        ReviewSubmitParam param = param("APPROVED", "同意发布");
        param.setCaseDecisions(List.of(decision(1, "ACCEPT", null), decision(2, "EDITED", "已人工修正步骤")));

        ReviewRecordBO bo = service.submit(VERSION_ID, param);

        ArgumentCaptor<TestCaseReviewRecordEntity> record =
                ArgumentCaptor.forClass(TestCaseReviewRecordEntity.class);
        verify(recordMapper).insert(record.capture());
        assertEquals("APPROVED", record.getValue().getDecision());
        assertEquals(fingerprintOf(defaultDrafts()), record.getValue().getDraftFingerprint());
        assertTrue(record.getValue().getCaseDecisions().contains("EDITED"));
        assertEquals("APPROVED", bo.getDecision());
        assertEquals(2, bo.getCaseDecisions().size());
    }

    @Test
    @DisplayName("门禁 1：报告指纹与当前草稿不一致 → REVIEW_REPORT_OUTDATED")
    void outdatedReportRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(defaultDrafts());
        TestCaseReviewReportEntity report = new TestCaseReviewReportEntity();
        report.setStatus(TestCaseReviewReportEntity.STATUS_SUCCESS);
        report.setDraftFingerprint("旧指纹");
        when(reportMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(report);

        BizException e = assertThrows(BizException.class,
                () -> service.submit(VERSION_ID, param("APPROVED", "同意")));
        assertEquals(ErrorCodes.REVIEW_REPORT_OUTDATED, e.getCode());
        verifyNoInteractions(recordMapper);
    }

    @Test
    @DisplayName("门禁 1：从未评审 → REVIEW_REPORT_OUTDATED")
    void noReportRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(defaultDrafts());
        when(reportMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);

        BizException e = assertThrows(BizException.class,
                () -> service.submit(VERSION_ID, param("APPROVED", "同意")));
        assertEquals(ErrorCodes.REVIEW_REPORT_OUTDATED, e.getCode());
    }

    @Test
    @DisplayName("门禁 2：某需求用例被全部驳回 → REVIEW_SUBMIT_INVALID")
    void allCasesRejectedRejected() {
        stubHealthy();
        ReviewSubmitParam param = param("APPROVED", "同意");
        param.setCaseDecisions(List.of(decision(1, "REJECTED", "步骤不可执行")));

        BizException e = assertThrows(BizException.class,
                () -> service.submit(VERSION_ID, param));
        assertEquals(ErrorCodes.REVIEW_SUBMIT_INVALID, e.getCode());
        assertTrue(e.getMessage().contains("R1"));
        verifyNoInteractions(recordMapper);
    }

    @Test
    @DisplayName("门禁 2：驳回部分用例但保留至少一条 → 通过")
    void partialRejectionPasses() {
        List<TestCaseDraftEntity> drafts = List.of(
                draftEntity(1, 1), draftEntity(2, 1), draftEntity(3, 2));
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        RequirementExtractionEntity ext = new RequirementExtractionEntity();
        ext.setStatus(RequirementExtractionEntity.STATUS_SUCCESS);
        when(requirementExtractionMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(ext);
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(drafts);
        stubRequirements(1, 2);
        stubUpToDateReport(drafts);
        AtomicReference<TestCaseReviewRecordEntity> inserted = new AtomicReference<>();
        doAnswer(inv -> { inserted.set(inv.getArgument(0)); return 1; }).when(recordMapper).insert(any());
        when(recordMapper.selectLatestByVersionId(VERSION_ID)).thenAnswer(inv -> inserted.get());
        ReviewSubmitParam param = param("APPROVED", "同意");
        param.setCaseDecisions(List.of(decision(1, "REJECTED", "步骤不可执行")));

        ReviewRecordBO bo = service.submit(VERSION_ID, param);
        assertEquals("APPROVED", bo.getDecision());
    }

    @Test
    @DisplayName("门禁 3：用例关联需求不存在（追溯断裂）→ REVIEW_SUBMIT_INVALID")
    void brokenTraceRejected() {
        List<TestCaseDraftEntity> drafts = List.of(draftEntity(1, 99));
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        RequirementExtractionEntity ext = new RequirementExtractionEntity();
        ext.setStatus(RequirementExtractionEntity.STATUS_SUCCESS);
        when(requirementExtractionMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(ext);
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(drafts);
        stubRequirements(1);
        stubUpToDateReport(drafts);

        BizException e = assertThrows(BizException.class,
                () -> service.submit(VERSION_ID, param("APPROVED", "同意")));
        assertEquals(ErrorCodes.REVIEW_SUBMIT_INVALID, e.getCode());
        assertTrue(e.getMessage().contains("C1"));
    }

    @Test
    @DisplayName("参数：整体驳回必须填意见")
    void rejectedWithoutCommentRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        BizException e = assertThrows(BizException.class,
                () -> service.submit(VERSION_ID, param("REJECTED", null)));
        assertEquals(ErrorCodes.PARAM_INVALID, e.getCode());
    }

    @Test
    @DisplayName("参数：驳回用例必须填意见")
    void rejectCaseWithoutCommentRejected() {
        stubHealthy();
        ReviewSubmitParam param = param("APPROVED", "同意");
        param.setCaseDecisions(List.of(decision(1, "REJECTED", null)));

        BizException e = assertThrows(BizException.class,
                () -> service.submit(VERSION_ID, param));
        assertEquals(ErrorCodes.REVIEW_SUBMIT_INVALID, e.getCode());
    }

    @Test
    @DisplayName("参数：决定引用不存在的用例")
    void unknownCaseSeqRejected() {
        stubHealthy();
        ReviewSubmitParam param = param("APPROVED", "同意");
        param.setCaseDecisions(List.of(decision(99, "ACCEPT", null)));

        BizException e = assertThrows(BizException.class,
                () -> service.submit(VERSION_ID, param));
        assertEquals(ErrorCodes.REVIEW_SUBMIT_INVALID, e.getCode());
    }

    @Test
    @DisplayName("聚合视图：报告与草稿一致 → reportUpToDate=true")
    void overviewUpToDate() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        List<TestCaseDraftEntity> drafts = defaultDrafts();
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(drafts);
        when(recordMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);
        when(reviewReportService.getLatestReport(VERSION_ID))
                .thenReturn(reportBO(TestCaseReviewReportEntity.STATUS_SUCCESS, fingerprintOf(drafts)));

        ReviewOverviewBO bo = service.getOverview(VERSION_ID, new PageQuery());
        assertEquals(VERSION_ID, bo.getVersionId());
        assertEquals(2, bo.getDrafts().getRecords().size());
        assertEquals(2L, bo.getDrafts().getTotal());
        assertNotNull(bo.getDraftFingerprint());
        assertTrue(bo.getReportUpToDate());
    }

    @Test
    @DisplayName("聚合视图：草稿被编辑后指纹失配 → reportUpToDate=false")
    void overviewOutdatedAfterEdit() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(defaultDrafts());
        // 报告基于“另一版草稿”的指纹
        when(reviewReportService.getLatestReport(VERSION_ID))
                .thenReturn(reportBO(TestCaseReviewReportEntity.STATUS_SUCCESS,
                        fingerprintOf(List.of(draftEntity(1, 1)))));

        ReviewOverviewBO bo = service.getOverview(VERSION_ID, new PageQuery());
        assertFalse(bo.getReportUpToDate());
    }

    @Test
    @DisplayName("v≥2 明确拒绝")
    void versionTwoRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(2));

        BizException e = assertThrows(BizException.class,
                () -> service.getOverview(VERSION_ID, new PageQuery()));
        assertEquals(ErrorCodes.REVIEW_REPORT_VERSION_UNSUPPORTED, e.getCode());
        verifyNoInteractions(recordMapper);
    }

    // ---------- 聚合视图分页（全量算指纹 + 内存切页） ----------

    @Test
    @DisplayName("分页：5 条草稿取第 2 页每页 2 条 → 当前页 2 条，total 为全量 5")
    void overviewSlicesCurrentPage() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        List<TestCaseDraftEntity> drafts = List.of(
                draftEntity(1, 1), draftEntity(2, 1), draftEntity(3, 2),
                draftEntity(4, 2), draftEntity(5, 2));
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(drafts);
        when(reportMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);
        when(recordMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);
        when(reviewReportService.getLatestReport(VERSION_ID)).thenReturn(null);

        PageQuery page = new PageQuery();
        page.setPageNum(2);
        page.setPageSize(2);
        ReviewOverviewBO bo = service.getOverview(VERSION_ID, page);

        assertEquals(5L, bo.getDrafts().getTotal());
        assertEquals(2, bo.getDrafts().getRecords().size());
        assertEquals(3, bo.getDrafts().getRecords().get(0).getSeq());
        assertEquals(4, bo.getDrafts().getRecords().get(1).getSeq());
        // 指纹基于全量 5 条而非当前页
        assertEquals(fingerprintOf(drafts), bo.getDraftFingerprint());
    }

    @Test
    @DisplayName("分页：越界页返回空列表而非异常")
    void overviewOutOfBoundsPageReturnsEmpty() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(draftMapper.selectByVersionId(VERSION_ID)).thenReturn(defaultDrafts());
        when(reportMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);
        when(recordMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);
        when(reviewReportService.getLatestReport(VERSION_ID)).thenReturn(null);

        PageQuery page = new PageQuery();
        page.setPageNum(9);
        page.setPageSize(20);
        ReviewOverviewBO bo = service.getOverview(VERSION_ID, page);

        assertEquals(2L, bo.getDrafts().getTotal());
        assertTrue(bo.getDrafts().getRecords().isEmpty());
    }
}
