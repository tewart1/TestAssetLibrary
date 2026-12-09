package com.asset.web.query;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import lombok.Data;

import java.util.List;

/**
 * 人工审核阶段单条草稿编辑入参。
 */
@Data
public class TestCaseDraftUpdateQuery {

    /** 用例标题 */
    private String title;

    /** 前置条件列表 */
    private List<String> preconditions;

    /** 操作步骤列表 */
    private List<String> steps;

    /** 预期结果 */
    private String expectedResult;

    /** 优先级：P0 / P1 / P2 */
    private String priority;

    /** 用例类型 */
    private String caseType;

    /** 风险点列表 */
    private List<String> riskPoints;

    /**
     * 入参校验：不合法直接抛 PARAM_INVALID，由全局异常收口返回失败信息。
     */
    public void check() {
        if (title == null || title.isBlank()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "title 不能为空");
        }
        if (preconditions == null || preconditions.isEmpty()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "preconditions 不能为空");
        }
        if (steps == null || steps.isEmpty()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "steps 不能为空");
        }
        if (expectedResult == null || expectedResult.isBlank()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "expectedResult 不能为空");
        }
        if (priority == null || priority.isBlank()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "priority 不能为空");
        }
        if (caseType == null || caseType.isBlank()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "caseType 不能为空");
        }
    }
}
