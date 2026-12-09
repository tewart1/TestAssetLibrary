package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 人工审核记录 VO。
 */
@Data
public class ReviewRecordVO {

    /**
     * 审核记录 id
     */
    private Long id;

    /**
     * 文档版本 id
     */
    private Long versionId;

    /**
     * 整体决定：APPROVED / REJECTED
     */
    private String decision;

    /**
     * 整体审核意见
     */
    private String comment;

    /**
     * 逐条用例决定
     */
    private List<CaseDecisionVO> caseDecisions;

    /**
     * 审核人 id
     */
    private Long reviewerId;

    /**
     * 提交时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime submitTime;

    /**
     * 逐条用例决定 VO
     */
    @Data
    public static class CaseDecisionVO {

        /**
         * 用例序号
         */
        private Integer caseSeq;

        /**
         * 决定：ACCEPT / EDITED / REJECTED
         */
        private String action;

        /**
         * 逐条意见
         */
        private String comment;
    }
}
