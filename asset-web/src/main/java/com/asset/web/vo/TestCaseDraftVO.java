package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 测试用例草稿展示。
 */
@Data
public class TestCaseDraftVO {

    /**
     * 用例序号，版本内唯一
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
     * 优先级：P0 / P1 / P2
     */
    private String priority;

    /**
     * 用例类型：FUNCTIONAL / BOUNDARY / NEGATIVE / SECURITY 等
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
     * 关联需求标题
     */
    private String requirementTitle;

    /**
     * 关联需求原文引文
     */
    private String requirementQuote;

    /**
     * 关联需求来源块 id
     */
    private String requirementBlockId;

    /**
     * 创建时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime updateTime;
}
