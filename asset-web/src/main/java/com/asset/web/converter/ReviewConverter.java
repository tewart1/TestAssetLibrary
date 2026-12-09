package com.asset.web.converter;

import com.asset.biz.bo.ReviewOverviewBO;
import com.asset.biz.bo.ReviewRecordBO;
import com.asset.biz.bo.ReviewReportBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.param.ReviewSubmitParam;
import com.asset.web.query.ReviewSubmitQuery;
import com.asset.web.vo.PageVO;
import com.asset.web.vo.ReviewOverviewVO;
import com.asset.web.vo.ReviewRecordVO;
import com.asset.web.vo.ReviewReportVO;
import com.asset.web.vo.TestCaseDraftVO;

import java.util.List;

/**
 * 评审域 Query → Param、BO → VO 转换器：集中承接 Controller 出入参装配，
 * Controller 只保留端点方法，避免转换私有方法在多个 Controller 膨胀。
 */
public final class ReviewConverter {

    private ReviewConverter() {
    }

    /** Query → Param：同名字段整体拷贝；caseDecisions 嵌套类型不一致需逐层转换 */
    public static ReviewSubmitParam toParam(ReviewSubmitQuery query) {
        ReviewSubmitParam param = BeanUtilX.map(query, ReviewSubmitParam.class);
        if (param == null) {
            return null;
        }
        // 必要例外：嵌套列表元素类型 Query/Param 不一致，BeanUtilX 无法整列表拷贝
        List<ReviewSubmitParam.CaseDecision> decisions = query.getCaseDecisions() == null
                ? List.of() : query.getCaseDecisions().stream()
                .map(d -> {
                    ReviewSubmitParam.CaseDecision decision = new ReviewSubmitParam.CaseDecision();
                    decision.setCaseSeq(d.getCaseSeq());
                    decision.setAction(d.getAction());
                    decision.setComment(d.getComment());
                    return decision;
                }).toList();
        param.setCaseDecisions(decisions);
        return param;
    }

    /** 聚合视图 BO → VO：草稿分页元信息拷贝 + 当前页草稿逐条转换 */
    public static ReviewOverviewVO toOverviewVO(ReviewOverviewBO bo) {
        PageVO<TestCaseDraftVO> drafts = PageVO.of(bo.getDrafts(), TestCaseDraftVO.class);
        return ReviewOverviewVO.builder()
                .versionId(bo.getVersionId())
                .draftFingerprint(bo.getDraftFingerprint())
                .drafts(drafts)
                .report(bo.getReport() == null ? null : toReportVO(bo.getReport()))
                .reportUpToDate(bo.getReportUpToDate())
                .latestReview(bo.getLatestReview() == null ? null : toRecordVO(bo.getLatestReview()))
                .build();
    }

    /** 报告 BO → VO：同名字段拷贝，嵌套 coverage / findings / risks 逐层转换 */
    public static ReviewReportVO toReportVO(ReviewReportBO bo) {
        return ReviewReportVO.builder()
                .versionId(bo.getVersionId())
                .status(bo.getStatus())
                .draftFingerprint(bo.getDraftFingerprint())
                .overall(bo.getOverall())
                .model(bo.getModel())
                .promptVersion(bo.getPromptVersion())
                .toolStepCount(bo.getToolStepCount())
                .findingCount(bo.getFindingCount())
                .highFindingCount(bo.getHighFindingCount())
                .errorMessage(bo.getErrorMessage())
                .durationMs(bo.getDurationMs())
                .reportTime(bo.getReportTime())
                .coverage(bo.getCoverage() == null ? List.of() : bo.getCoverage().stream()
                        .map(c -> ReviewReportVO.CoverageVO.builder()
                                .requirementSeq(c.getRequirementSeq())
                                .caseSeqs(c.getCaseSeqs())
                                .caseTypes(c.getCaseTypes())
                                .gap(c.getGap())
                                .build())
                        .toList())
                .findings(bo.getFindings() == null ? List.of() : bo.getFindings().stream()
                        .map(f -> ReviewReportVO.FindingVO.builder()
                                .requirementSeq(f.getRequirementSeq())
                                .caseSeq(f.getCaseSeq())
                                .issueType(f.getIssueType())
                                .severity(f.getSeverity())
                                .evidenceQuote(f.getEvidenceQuote())
                                .suggestion(f.getSuggestion())
                                .build())
                        .toList())
                .uncertaintyRisks(bo.getUncertaintyRisks() == null ? List.of() : bo.getUncertaintyRisks().stream()
                        .map(r -> ReviewReportVO.UncertaintyRiskVO.builder()
                                .requirementSeq(r.getRequirementSeq())
                                .type(r.getType())
                                .quote(r.getQuote())
                                .affectedCaseSeqs(r.getAffectedCaseSeqs())
                                .build())
                        .toList())
                .uncheckedItems(bo.getUncheckedItems())
                .build();
    }

    /** 审核记录 BO → VO：同名字段拷贝，嵌套逐条决定逐层转换 */
    public static ReviewRecordVO toRecordVO(ReviewRecordBO bo) {
        return ReviewRecordVO.builder()
                .id(bo.getId())
                .versionId(bo.getVersionId())
                .decision(bo.getDecision())
                .comment(bo.getComment())
                .caseDecisions(bo.getCaseDecisions() == null ? List.of() : bo.getCaseDecisions().stream()
                        .map(d -> ReviewRecordVO.CaseDecisionVO.builder()
                                .caseSeq(d.getCaseSeq())
                                .action(d.getAction())
                                .comment(d.getComment())
                                .build())
                        .toList())
                .reviewerId(bo.getReviewerId())
                .submitTime(bo.getSubmitTime())
                .build();
    }
}
