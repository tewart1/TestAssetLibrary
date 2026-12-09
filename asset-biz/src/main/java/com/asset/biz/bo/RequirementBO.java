package com.asset.biz.bo;

import lombok.Data;

import java.util.List;

/**
 * 结构化需求条目 BO（展示形态）：语义产物 + 确定性定位。
 */
@Data
public class RequirementBO {

    /**
     * 版本内序号，展示为 R{seq}
     */
    private Integer seq;

    /**
     * 需求标题
     */
    private String title;

    /**
     * 来源块 id
     */
    private String blockId;

    /**
     * 标题路径（章节层级）
     */
    private List<String> headingPath;

    /**
     * 来源块起始行，1-based 含
     */
    private Integer lineStart;

    /**
     * 来源块结束行，1-based 含
     */
    private Integer lineEnd;

    /**
     * 需求原文逐字引文
     */
    private String sourceQuote;

    /**
     * 业务规则列表
     */
    private List<String> businessRules;

    /**
     * 不确定性条目列表
     */
    private List<UncertaintyBO> uncertainties;
}
