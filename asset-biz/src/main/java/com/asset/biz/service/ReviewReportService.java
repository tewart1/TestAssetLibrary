package com.asset.biz.service;

import com.asset.biz.bo.ReviewReportBO;

/**
 * 评审报告服务接口：触发 Review Agent 评估并落报告；查询最新报告。
 */
public interface ReviewReportService {

    /**
     * 触发评审：读需求与草稿 → 取原文 → 调 asset-ai Agent → 复核 → 落报告（只增不改）。
     *
     * @param versionId 文档版本 id
     * @return 评审报告 BO
     */
    ReviewReportBO review(Long versionId);

    /**
     * 查询最新评审报告；从未评审返回 status 为 null 的空壳 BO。
     *
     * @param versionId 文档版本 id
     * @return 最新评审报告 BO
     */
    ReviewReportBO getLatestReport(Long versionId);
}
