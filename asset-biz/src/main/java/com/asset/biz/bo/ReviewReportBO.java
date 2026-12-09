package com.asset.biz.bo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 评审报告展示形态（1.4）。执行摘要 + 报告主体；null status 表示从未评审。
 */
@Data
@Builder
public class ReviewReportBO {

    private Long versionId;

    /** SUCCESS / FAILED / null（从未评审） */
    private String status;

    /** 评审时草稿集指纹，与当前指纹不一致即报告过期 */
    private String draftFingerprint;

    /** PASS / PASS_WITH_CONCERNS / NEEDS_REWORK */
    private String overall;

    private String model;

    private Integer promptVersion;

    private Integer toolStepCount;

    private Integer findingCount;

    private Integer highFindingCount;

    private String errorMessage;

    private Long durationMs;

    private LocalDateTime reportTime;

    private List<ReviewCoverageBO> coverage;

    private List<ReviewFindingBO> findings;

    private List<ReviewUncertaintyRiskBO> uncertaintyRisks;

    private List<String> uncheckedItems;

    @Data
    @Builder
    public static class ReviewCoverageBO {
        private Integer requirementSeq;
        private List<Integer> caseSeqs;
        private List<String> caseTypes;
        private String gap;
    }

    @Data
    @Builder
    public static class ReviewFindingBO {
        private Integer requirementSeq;
        private Integer caseSeq;
        private String issueType;
        private String severity;
        private String evidenceQuote;
        private String suggestion;
    }

    @Data
    @Builder
    public static class ReviewUncertaintyRiskBO {
        private Integer requirementSeq;
        private String type;
        private String quote;
        private List<Integer> affectedCaseSeqs;
    }
}
