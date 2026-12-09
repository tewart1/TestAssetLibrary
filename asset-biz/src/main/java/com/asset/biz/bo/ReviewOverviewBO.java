package com.asset.biz.bo;

import lombok.Data;

/**
 * 审核页聚合视图 BO（1.4）：草稿当前页（含需求依据快照）+ 评审报告 + 最新审核记录。
 * reportUpToDate 是提交审核的前置条件：报告必须基于当前草稿集（指纹一致）；
 * 指纹基于全量草稿计算，分页只影响展示不影响门禁。
 */
@Data
public class ReviewOverviewBO {

    /**
     * 文档版本 id
     */
    private Long versionId;

    /**
     * 当前草稿集指纹（基于全量草稿）
     */
    private String draftFingerprint;

    /**
     * 草稿当前页
     */
    private PageBO<TestCaseDraftBO> drafts;

    /**
     * 最新评审报告；从未评审为 null
     */
    private ReviewReportBO report;

    /**
     * 报告是否与当前草稿集匹配（非空且指纹一致且 SUCCESS）
     */
    private Boolean reportUpToDate;

    /**
     * 最新审核记录；从未提交为 null
     */
    private ReviewRecordBO latestReview;
}
