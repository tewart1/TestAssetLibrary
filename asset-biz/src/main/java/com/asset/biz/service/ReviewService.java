package com.asset.biz.service;

import com.asset.biz.bo.ReviewOverviewBO;
import com.asset.biz.bo.ReviewRecordBO;
import com.asset.biz.common.PageQuery;
import com.asset.biz.param.ReviewSubmitParam;

/**
 * 人工审核服务接口：审核页聚合视图与审核提交（程序门禁 + 审核记录）。
 */
public interface ReviewService {

    /**
     * 审核页聚合视图（草稿分页展示）：草稿当前页 + 需求依据 + 评审报告 + 风险项 + 最新审核记录。
     * 草稿集指纹仍基于全量草稿计算（门禁依据），分页仅影响展示。
     *
     * @param versionId 文档版本 id
     * @param page      分页参数（继承分页基类）
     * @return 审核页聚合视图
     */
    ReviewOverviewBO getOverview(Long versionId, PageQuery page);

    /**
     * 提交审核：门禁校验（报告未过期 / 覆盖完整 / 追溯健全 / 驳回意见齐全）后落审核记录。
     *
     * @param versionId 文档版本 id
     * @param param     提交审核入参
     * @return 审核记录 BO
     */
    ReviewRecordBO submit(Long versionId, ReviewSubmitParam param);
}
