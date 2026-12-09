package com.asset.biz.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 提取结果 = 最近一次执行摘要 + 当前生效的需求条目。
 * 从未提取过时执行摘要字段为 null、requirements 为空列表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExtractionResultBO {

    /** 文档版本 id */
    private Long versionId;

    /** SUCCESS / FAILED，从未提取为 null */
    private String status;

    /** 提取使用的模型名 */
    private String model;

    /** 提取提示词版本 */
    private Integer promptVersion;

    /** 文档分块数 */
    private Integer blockCount;

    /** 提取出的需求数 */
    private Integer requirementCount;

    /** 最近一次失败原因 */
    private String errorMessage;

    /** 提取耗时毫秒 */
    private Long durationMs;

    /** 提取时间 */
    private LocalDateTime extractionTime;

    /** 当前生效的需求条目 */
    private List<RequirementBO> requirements;
}
