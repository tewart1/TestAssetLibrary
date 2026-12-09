package com.asset.biz.param;

import lombok.Data;

import java.util.List;

/**
 * 提交人工审核入参：整体决定 + 逐条用例决定。
 */
@Data
public class ReviewSubmitParam {

    /**
     * 整体决定：APPROVED / REJECTED；REJECTED 必填整体意见
     */
    private String decision;

    /**
     * 整体意见（REJECTED 必填）
     */
    private String comment;

    /**
     * 逐条决定；未提及的用例默认视为接受
     */
    private List<CaseDecision> caseDecisions;

    /**
     * 逐条用例决定入参
     */
    @Data
    public static class CaseDecision {

        /**
         * 用例序号
         */
        private Integer caseSeq;

        /**
         * 决定：ACCEPT / EDITED / REJECTED；REJECTED 必填意见
         */
        private String action;

        /**
         * 逐条意见（REJECTED 必填）
         */
        private String comment;
    }
}
