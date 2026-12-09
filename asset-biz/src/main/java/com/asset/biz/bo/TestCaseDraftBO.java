package com.asset.biz.bo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 测试用例草稿 BO。JSON 列表在业务层反序列化。
 */
@Data
public class TestCaseDraftBO {

    /**
     * 用例序号，版本内唯一，展示为 C{seq}
     */
    private Integer seq;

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

    /**
     * 关联需求序号
     */
    private Integer requirementSeq;

    /**
     * 关联需求标题（生成时快照）
     */
    private String requirementTitle;

    /**
     * 关联需求原文引文（生成时快照）
     */
    private String requirementQuote;

    /**
     * 关联需求来源块 id（生成时快照）
     */
    private String requirementBlockId;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
