package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * test_case_review_report 表映射。评审报告执行记录只增不改，失败也落一条；
 * 最新一条即当前报告，draft_fingerprint 绑定评估时的草稿集。
 */
@Data
public class TestCaseReviewReportEntity {

    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    private Long id;

    private Long documentVersionId;

    /** SUCCESS / FAILED */
    private String status;

    /** 评审时草稿集 SHA-256 指纹，十六进制小写 */
    private String draftFingerprint;

    /** PASS / PASS_WITH_CONCERNS / NEEDS_REWORK，失败时为空 */
    private String overall;

    /** 完整评审报告 JSON：{overall, coverage, findings, uncertaintyRisks, uncheckedItems} */
    private String reportJson;

    private String model;

    private Integer promptVersion;

    /** Agent 工具调用步数，观测用 */
    private Integer toolStepCount;

    private Integer findingCount;

    private Integer highFindingCount;

    private String errorMessage;

    private Long durationMs;

    private Long createBy;

    private LocalDateTime createTime;
}
