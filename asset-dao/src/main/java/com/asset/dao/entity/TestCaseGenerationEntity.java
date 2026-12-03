package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * test_case_generation 表映射。执行记录只增不改，失败也落一条。
 */
@Data
public class TestCaseGenerationEntity {

    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    private Long id;

    private Long documentVersionId;

    /** SUCCESS / FAILED */
    private String status;

    private Long testSkillId;

    private Integer testSkillVersion;

    private String model;

    private Integer promptVersion;

    private Integer caseCount;

    private String errorMessage;

    private Long durationMs;

    private Long createBy;

    private LocalDateTime createTime;
}
