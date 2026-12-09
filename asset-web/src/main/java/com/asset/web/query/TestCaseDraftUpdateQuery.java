package com.asset.web.query;

import lombok.Data;

import java.util.List;

/**
 * 人工审核阶段单条草稿编辑入参。
 */
@Data
public class TestCaseDraftUpdateQuery {

    /**
     * 用例标题
     */
    private String title;

    /**
     * 前置条件列表
     */
    private List<String> preconditions;

    /**
     * 操作步骤列表
     */
    private List<String> steps;

    /**
     * 预期结果
     */
    private String expectedResult;

    /**
     * 优先级：P0 / P1 / P2
     */
    private String priority;

    /**
     * 用例类型
     */
    private String caseType;

    /**
     * 风险点列表
     */
    private List<String> riskPoints;

    /**
     * 入参校验（Controller 调用，返回错误信息，null 表示通过）。
     *
     * @return 错误信息，null 表示通过
     */
    public String check() {
        if (title == null || title.isBlank()) {
            return "参数错误，title 不能为空";
        }
        if (preconditions == null || preconditions.isEmpty()) {
            return "参数错误，preconditions 不能为空";
        }
        if (steps == null || steps.isEmpty()) {
            return "参数错误，steps 不能为空";
        }
        if (expectedResult == null || expectedResult.isBlank()) {
            return "参数错误，expectedResult 不能为空";
        }
        if (priority == null || priority.isBlank()) {
            return "参数错误，priority 不能为空";
        }
        if (caseType == null || caseType.isBlank()) {
            return "参数错误，caseType 不能为空";
        }
        return null;
    }
}
