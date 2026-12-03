package com.asset.biz.ai;

import lombok.Data;

import java.util.List;

/** asset-ai 返回的测试用例草稿。字段固定，与 Python schema 对应。 */
@Data
public class AiTestCaseDraft {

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
}
