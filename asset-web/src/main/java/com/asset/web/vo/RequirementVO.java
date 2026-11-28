package com.asset.web.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/** 结构化需求条目：语义产物 + 确定性定位（行号 1-based 含端点） */
@Data
@Builder
public class RequirementVO {

    private Integer seq;

    private String title;

    private String blockId;

    private List<String> headingPath;

    private Integer lineStart;

    private Integer lineEnd;

    private String sourceQuote;

    private List<String> businessRules;

    private List<String> acceptanceCriteria;

    private List<UncertaintyVO> uncertainties;
}
