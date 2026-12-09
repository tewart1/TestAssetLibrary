package com.asset.biz.ai;

import lombok.Data;

import java.util.List;

/**
 * asset-ai 评审报告主体。字段固定，与 Python ReviewReport schema 对应；
 * 结构合法性由 Python pydantic 与 Java 复核（ReviewReportServiceImpl.verify）双闸门保证。
 */
@Data
public class AiReviewReport {

    /** PASS / PASS_WITH_CONCERNS / NEEDS_REWORK */
    private String overall;

    private List<ReviewCoverage> coverage;

    private List<ReviewFinding> findings;

    private List<ReviewUncertaintyRisk> uncertaintyRisks;

    private List<String> uncheckedItems;

    @Data
    public static class ReviewCoverage {
        private Integer requirementSeq;
        private List<Integer> caseSeqs;
        private List<String> caseTypes;
        private String gap;
    }

    @Data
    public static class ReviewFinding {
        /** 与 caseSeq 二选一 */
        private Integer requirementSeq;
        /** 与 requirementSeq 二选一 */
        private Integer caseSeq;
        private String issueType;
        private String severity;
        private String evidenceQuote;
        private String suggestion;
    }

    @Data
    public static class ReviewUncertaintyRisk {
        private Integer requirementSeq;
        private String type;
        private String quote;
        private List<Integer> affectedCaseSeqs;
    }
}
