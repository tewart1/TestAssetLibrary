package com.asset.biz.bo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 提取结果 = 最近一次执行摘要 + 当前生效的需求条目。
 * 从未提取过时执行摘要字段为 null、requirements 为空列表。
 */
@Data
@Builder
public class ExtractionResultBO {

    private Long versionId;

    /** SUCCESS / FAILED，从未提取为 null */
    private String status;

    private String model;

    private Integer promptVersion;

    private Integer blockCount;

    private Integer requirementCount;

    private String errorMessage;

    private Long durationMs;

    private LocalDateTime extractionTime;

    private List<RequirementBO> requirements;
}
