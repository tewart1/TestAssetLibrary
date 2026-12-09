package com.asset.biz.param;

import lombok.Data;

import java.util.List;

/**
 * 1.4 人工审核阶段单条草稿编辑入参。
 * 需求追溯快照字段（requirement_seq 等）不在可编辑范围：追溯由生成时的需求快照锁定。
 * 注意：编辑会改变草稿集指纹，当前评审报告随即失效，需重新评估后才能提交审核。
 */
@Data
public class DraftUpdateParam {

    private String title;

    private List<String> preconditions;

    private List<String> steps;

    private String expectedResult;

    /** P0 / P1 / P2 / P3 */
    private String priority;

    /** 正常 / 异常 / 边界 / 回归 */
    private String caseType;

    private List<String> riskPoints;
}
