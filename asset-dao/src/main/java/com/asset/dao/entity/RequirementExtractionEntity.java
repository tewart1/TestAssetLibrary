package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * requirement_extraction 表映射。执行记录只增不改：失败也落一条，供诊断与评估。
 */
@Data
public class RequirementExtractionEntity {

    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    private Long id;

    private Long documentVersionId;

    /** SUCCESS / FAILED */
    private String status;

    private String model;

    private Integer promptVersion;

    private Integer blockCount;

    private Integer requirementCount;

    private String errorMessage;

    private Long durationMs;

    private Long createBy;

    private LocalDateTime createTime;
}
