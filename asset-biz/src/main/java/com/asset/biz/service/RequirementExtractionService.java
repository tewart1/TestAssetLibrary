package com.asset.biz.service;

import com.asset.biz.bo.ExtractionResultBO;

/**
 * PRD 1.2 结构化需求编排契约。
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
     */
    ExtractionResultBO extract(Long versionId);

    /** 查询当前生效需求条目 + 最近一次执行摘要；从未提取时 status 为 null */
    ExtractionResultBO getRequirements(Long versionId);
}
