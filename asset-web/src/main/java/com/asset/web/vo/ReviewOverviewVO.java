package com.asset.web.vo;

import lombok.Data;

/**
 * 审核页聚合视图 VO：草稿当前页（含需求依据快照）+ 评审报告 + 最新审核记录。
 */
@Data
public class ReviewOverviewVO {

    /**
     * 文档版本 id
     */
    private Long versionId;

    /**
     * 当前草稿集指纹（基于全量草稿计算）
     */
    private String draftFingerprint;

    /**
     * 草稿当前页
     */
    private PageVO<TestCaseDraftVO> drafts;

    /**
     * 最新评审报告；从未评审为 null
     */
    private ReviewReportVO report;

    /**
     * 报告是否与当前草稿集匹配：false 时提交审核会被门禁拦截
     */
    private Boolean reportUpToDate;

    /**
     * 最新审核记录；从未提交为 null
     */
    private ReviewRecordVO latestReview;
}
