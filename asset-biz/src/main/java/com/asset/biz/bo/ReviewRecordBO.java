package com.asset.biz.bo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 人工审核记录 BO（1.4），对应 test_case_review_record 一次提交。
 */
@Data
public class ReviewRecordBO {

    /**
     * 审核记录 id
     */
    private Long id;

    /**
     * 文档版本 id
     */
    private Long versionId;

    /**
     * 整体决定：APPROVED / REJECTED
     */
    private String decision;

    /**
     * 整体意见
     */
    private String comment;

    /**
     * 逐条用例决定列表
     */
    private List<CaseDecisionBO> caseDecisions;

    /**
     * 审核人 id
     */
    private Long reviewerId;

    /**
     * 提交时间
     */
    private LocalDateTime submitTime;

    /**
     * 逐条用例决定 BO
     */
    @Data
    public static class CaseDecisionBO {

        /**
         * 用例序号
         */
        private Integer caseSeq;

        /**
         * 决定：ACCEPT / EDITED / REJECTED
         */
        private String action;

        /**
         * 逐条意见
         */
        private String comment;
    }
}
