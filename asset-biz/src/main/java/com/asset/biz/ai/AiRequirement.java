package com.asset.biz.ai;

import lombok.Data;

import java.util.List;

/** asset-ai 返回的需求条目：LLM 语义产物 + 代码回填的定位 */
@Data
public class AiRequirement {

    private Integer seq;

    private String title;

    private String blockId;

    private List<String> headingPath;

    private Integer lineStart;

    private Integer lineEnd;

    private String sourceQuote;

    private List<String> businessRules;

    private List<String> acceptanceCriteria;

    private List<AiUncertainty> uncertainties;
}
