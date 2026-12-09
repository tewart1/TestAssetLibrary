package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 人工审核记录 VO。
 */
@Data
@Builder
public class ReviewRecordVO {

    private Long id;

    private Long versionId;

    /** APPROVED / REJECTED */
    private String decision;

    private String comment;

    private List<CaseDecisionVO> caseDecisions;

    private Long reviewerId;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime submitTime;

    @Data
    @Builder
    public static class CaseDecisionVO {
        private Integer caseSeq;
        private String action;
        private String comment;
    }
}
