package com.asset.web.query;

import lombok.Data;

import java.util.List;

/**
 * 提交人工审核入参。
 */
@Data
public class ReviewSubmitQuery {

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
    private List<CaseDecisionQuery> caseDecisions;

    /**
     * 入参校验（Controller 调用，返回错误信息，null 表示通过）。
     *
     * @return 错误信息，null 表示通过
     */
    public String check() {
        if (decision == null || decision.isBlank()) {
            return "参数错误，decision 不能为空";
        }
        if (caseDecisions != null) {
            for (CaseDecisionQuery decisionItem : caseDecisions) {
                if (decisionItem.getCaseSeq() == null) {
                    return "参数错误，逐条决定 caseSeq 不能为空";
                }
                if (decisionItem.getAction() == null || decisionItem.getAction().isBlank()) {
                    return "参数错误，用例 C" + decisionItem.getCaseSeq() + " 决定 action 不能为空";
                }
            }
        }
        return null;
    }

    /**
     * 逐条决定入参。
     */
    @Data
    public static class CaseDecisionQuery {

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
