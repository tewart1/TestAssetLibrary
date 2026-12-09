package com.asset.biz.bo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 人工审核记录展示形态（1.4），对应 test_case_review_record 一次提交。
 */
@Data
@Builder
public class ReviewRecordBO {

    private Long id;

    private Long versionId;

    /** APPROVED / REJECTED */
    private String decision;

    private String comment;

    private List<CaseDecisionBO> caseDecisions;

    private Long reviewerId;

    private LocalDateTime submitTime;

    @Data
    @Builder
    public static class CaseDecisionBO {
        private Integer caseSeq;
        /** ACCEPT / EDITED / REJECTED */
        private String action;
        private String comment;
    }
}
