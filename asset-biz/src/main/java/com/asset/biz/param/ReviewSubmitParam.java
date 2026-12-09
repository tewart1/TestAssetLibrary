package com.asset.biz.param;

import lombok.Data;

import java.util.List;

/**
 * 1.4 提交人工审核入参：整体决定 + 逐条用例决定。
 */
@Data
public class ReviewSubmitParam {

    /** APPROVED / REJECTED；REJECTED 必填整体意见 */
    private String decision;

    private String comment;

    /** 逐条决定；未提及的用例默认视为接受 */
    private List<CaseDecision> caseDecisions;

    @Data
    public static class CaseDecision {

        private Integer caseSeq;

        /** ACCEPT / EDITED / REJECTED；REJECTED 必填意见 */
        private String action;

        private String comment;
    }
}
