package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 评审报告 VO = 执行摘要 + 报告主体（覆盖 / 问题 / 风险 / 未检查项）。
 */
@Data
@Builder
public class ReviewReportVO {

    private Long versionId;

    /** SUCCESS / FAILED / null（从未评审） */
    private String status;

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

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime reportTime;

    private List<CoverageVO> coverage;

    private List<FindingVO> findings;

    private List<UncertaintyRiskVO> uncertaintyRisks;

    private List<String> uncheckedItems;

    @Data
    @Builder
    public static class CoverageVO {
        private Integer requirementSeq;
        private List<Integer> caseSeqs;
        private List<String> caseTypes;
        private String gap;
    }

    @Data
    @Builder
    public static class FindingVO {
        private Integer requirementSeq;
        private Integer caseSeq;
        private String issueType;
        private String severity;
        private String evidenceQuote;
        private String suggestion;
    }

    @Data
    @Builder
    public static class UncertaintyRiskVO {
        private Integer requirementSeq;
        private String type;
        private String quote;
        private List<Integer> affectedCaseSeqs;
    }
}
