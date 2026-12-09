package com.asset.biz.service;

import com.asset.biz.bo.ExtractionResultBO;
import com.asset.biz.bo.RequirementPageBO;
import com.asset.biz.common.PageQuery;

/**
 * 需求提取服务接口：PRD 1.2 结构化需求编排契约。
 *
 * <p>关键约定：
 * <ul>
 * <li>仅对 version_no = 1 开放；v≥2 属第二章变更维护，明确拒绝而非静默跳过</li>
 * <li>定位由代码生成：Java 侧对 asset-ai 返回做落库前复核（块文本逐字回放 + 引文子串），
 *     防跨进程契约漂移与幻觉</li>
 * <li>重跑 = 事务内整版本替换需求条目 + 追加执行记录；失败也落 FAILED 记录，
 *     不写半份需求数据，版本本体零影响</li>
 * </ul>
 */
public interface RequirementExtractionService {

    /**
     * 同步提取。成功：替换落库并返回结果；失败：落 FAILED 执行记录后抛 BizException。
     *
     * @param versionId 文档版本 id
     * @return 提取结果（执行摘要 + 全量需求条目）
     */
    ExtractionResultBO extract(Long versionId);

    /**
     * 查询当前生效全量需求条目 + 最近一次执行摘要；从未提取时 status 为 null（供内部编排复用）。
     *
     * @param versionId 文档版本 id
     * @return 提取结果（执行摘要 + 全量需求条目）
     */
    ExtractionResultBO getRequirements(Long versionId);

    /**
     * 分页查询需求条目 + 最近一次执行摘要（列表页接口）。
     *
     * @param versionId 文档版本 id
     * @param page      分页参数（继承分页基类）
     * @return 执行摘要 + 当前页需求条目
     */
    RequirementPageBO pageRequirements(Long versionId, PageQuery page);
}
