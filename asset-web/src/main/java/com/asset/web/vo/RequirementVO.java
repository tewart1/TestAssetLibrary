package com.asset.web.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 结构化需求条目：语义产物 + 确定性定位（行号 1-based 含端点） */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RequirementVO {

    /** 需求序号，版本内唯一 */
    private Integer seq;

    /** 需求标题 */
    private String title;

    /** 来源块 id */
    private String blockId;

    /** 标题路径（章节层级） */
    private List<String> headingPath;

    /** 来源起始行（1-based） */
    private Integer lineStart;

    /** 来源结束行（1-based，含端点） */
    private Integer lineEnd;

    /** 需求原文逐字引文 */
    private String sourceQuote;

    /** 业务规则列表 */
    private List<String> businessRules;

    /** 不确定性条目列表 */
    private List<UncertaintyVO> uncertainties;
}
