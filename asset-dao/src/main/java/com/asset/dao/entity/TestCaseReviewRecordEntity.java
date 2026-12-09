package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * test_case_review_record 表映射。人工审核记录一次提交一条，只增不改；
 * 是第 5 步正式发布保存审核记录的数据来源。
 */
@Data
public class TestCaseReviewRecordEntity {

    public static final String DECISION_APPROVED = "APPROVED";
    public static final String DECISION_REJECTED = "REJECTED";

    private Long id;

    private Long documentVersionId;

    /** 审核对应的草稿集 SHA-256 指纹 */
    private String draftFingerprint;

    /** APPROVED / REJECTED */
    private String decision;

    private String comment;

    /** 逐条决定 JSON：[{case_seq, action, comment}]，action=ACCEPT/EDITED/REJECTED */
    private String caseDecisions;

    private Long createBy;

    private LocalDateTime createTime;
}
