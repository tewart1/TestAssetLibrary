package com.asset.biz.bo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/** 结构化需求条目（展示形态）：语义产物 + 确定性定位 */
@Data
@Builder
public class RequirementBO {

    /** 版本内序号，展示为 R{seq} */
    private Integer seq;

    private String title;

    private String blockId;

    private List<String> headingPath;

    /** 来源块起始行，1-based 含 */
    private Integer lineStart;

    /** 来源块结束行，1-based 含 */
    private Integer lineEnd;

    private String sourceQuote;

    private List<String> businessRules;

    private List<String> acceptanceCriteria;

    private List<UncertaintyBO> uncertainties;
}
