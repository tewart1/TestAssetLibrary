package com.asset.biz.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 需求条目分页查询结果 BO：最近一次提取执行摘要 + 当前页需求条目。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RequirementPageBO {

    /** 文档版本 id */
    private Long versionId;

    /** 最近一次提取状态：SUCCESS / FAILED / null（从未提取） */
    private String status;

    /** 提取使用的模型名 */
    private String model;

    /** 提取提示词版本 */
    private Integer promptVersion;

    /** 切块数量 */
    private Integer blockCount;

    /** 需求条目总数（提取时统计） */
    private Integer requirementCount;

    /** 最近一次失败原因 */
    private String errorMessage;

    /** 提取耗时毫秒 */
    private Long durationMs;

    /** 提取时间 */
    private LocalDateTime extractionTime;

    /** 当前页需求条目 */
    private PageBO<RequirementBO> page;
}
