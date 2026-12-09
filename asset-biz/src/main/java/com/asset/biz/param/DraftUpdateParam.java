package com.asset.biz.param;

import lombok.Data;

import java.util.List;

/**
 * 人工审核阶段单条草稿编辑入参。
 * 需求追溯快照字段（requirement_seq 等）不在可编辑范围：追溯由生成时的需求快照锁定。
 * 注意：编辑会改变草稿集指纹，当前评审报告随即失效，需重新评估后才能提交审核。
 */
@Data
public class DraftUpdateParam {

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
     * 优先级：P0 / P1 / P2 / P3
     */
    private String priority;

    /**
     * 用例类型：正常 / 异常 / 边界 / 回归
     */
    private String caseType;

    /**
     * 风险点列表
     */
    private List<String> riskPoints;
}
