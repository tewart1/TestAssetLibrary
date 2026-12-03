package com.asset.web.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 测试用例草稿展示。
 */
@Data
@Builder
public class TestCaseDraftVO {

    private Integer seq;

    private String title;

    private List<String> preconditions;

    private List<String> steps;

    private String expectedResult;

    private String priority;

    private String caseType;

    private List<String> riskPoints;

    private Integer requirementSeq;

    private String requirementTitle;

    private String requirementQuote;

    private String requirementBlockId;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
