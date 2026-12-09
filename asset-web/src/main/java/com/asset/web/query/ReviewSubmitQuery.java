package com.asset.web.query;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import lombok.Data;

import java.util.List;

/**
 * 提交人工审核入参。
 */
@Data
public class ReviewSubmitQuery {

    /** APPROVED / REJECTED；REJECTED 必填整体意见 */
    private String decision;

    /** 整体意见（REJECTED 必填） */
    private String comment;

    /** 逐条决定；未提及的用例默认视为接受 */
    private List<CaseDecisionQuery> caseDecisions;

    /**
     * 入参校验：不合法直接抛 PARAM_INVALID，由全局异常收口返回失败信息。
     */
    public void check() {
        if (decision == null || decision.isBlank()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "decision 不能为空");
        }
        if (caseDecisions != null) {
            for (CaseDecisionQuery decisionItem : caseDecisions) {
                if (decisionItem.getCaseSeq() == null) {
                    throw new BizException(ErrorCodes.PARAM_INVALID, "逐条决定 caseSeq 不能为空");
                }
                if (decisionItem.getAction() == null || decisionItem.getAction().isBlank()) {
                    throw new BizException(ErrorCodes.PARAM_INVALID,
                            "用例 C" + decisionItem.getCaseSeq() + " 决定 action 不能为空");
                }
            }
        }
    }

    /**
     * 逐条决定入参。
     */
    @Data
    public static class CaseDecisionQuery {

        /** 用例序号 */
        private Integer caseSeq;

        /** ACCEPT / EDITED / REJECTED；REJECTED 必填意见 */
        private String action;

        /** 逐条意见（REJECTED 必填） */
        private String comment;
    }
}
