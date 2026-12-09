package com.asset.biz.ai;

import lombok.Data;

import java.util.List;

/**
 * 评审请求中的用例草稿契约 DTO。只含 asset-ai 契约字段：
 * 草稿 BO 的时间 / id 等内部字段不进 AI 请求体（与 AiGenerateCasesClient 裁剪 test_skill 同一约束）。
 */
@Data
public class AiReviewCase {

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
