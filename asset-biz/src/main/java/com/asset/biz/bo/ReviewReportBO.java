package com.asset.biz.bo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 评审报告 BO（1.4）。执行摘要 + 报告主体；null status 表示从未评审。
 */
@Data
public class ReviewReportBO {

    /**
     * 文档版本 id
     */
    private Long versionId;

    /**
     * 评审状态：SUCCESS / FAILED / null（从未评审）
     */
    private String status;

    /**
     * 评审时草稿集指纹，与当前指纹不一致即报告过期
     */
    private String draftFingerprint;

    /**
     * 整体结论：PASS / PASS_WITH_CONCERNS / NEEDS_REWORK
     */
    private String overall;

    /**
     * 评审使用的模型名
     */
    private String model;

    /**
     * 评审提示词版本
     */
    private Integer promptVersion;

    /**
     * Agent 工具调用步数
     */
    private Integer toolStepCount;

    /**
     * 问题总数
     */
    private Integer findingCount;

    /**
     * 高严重度问题数
     */
    private Integer highFindingCount;

    /**
     * 失败原因
     */
    private String errorMessage;

    /**
     * 评审耗时毫秒
     */
    private Long durationMs;

    /**
     * 报告时间
     */
    private LocalDateTime reportTime;

    /**
     * 需求覆盖列表
     */
    private List<ReviewCoverageBO> coverage;

    /**
     * 问题列表
     */
    private List<ReviewFindingBO> findings;

    /**
     * 不确定性风险列表
     */
    private List<ReviewUncertaintyRiskBO> uncertaintyRisks;

    /**
     * 未检查项列表
     */
    private List<String> uncheckedItems;

    /**
     * 需求覆盖项 BO
     */
    @Data
    public static class ReviewCoverageBO {

        /**
         * 需求序号
         */
        private Integer requirementSeq;

        /**
         * 覆盖该需求的用例序号列表
         */
        private List<Integer> caseSeqs;

        /**
         * 覆盖该需求的用例类型列表
         */
        private List<String> caseTypes;

        /**
         * 覆盖缺口说明
         */
        private String gap;
    }

    /**
     * 问题项 BO
     */
    @Data
    public static class ReviewFindingBO {

        /**
         * 关联需求序号（与 caseSeq 二选一）
         */
        private Integer requirementSeq;

        /**
         * 关联用例序号（与 requirementSeq 二选一）
         */
        private Integer caseSeq;

        /**
         * 问题类型
         */
        private String issueType;

        /**
         * 严重程度：HIGH / MEDIUM / LOW
         */
        private String severity;

        /**
         * 证据引文
         */
        private String evidenceQuote;

        /**
         * 修改建议
         */
        private String suggestion;
    }

    /**
     * 不确定性风险项 BO
     */
    @Data
    public static class ReviewUncertaintyRiskBO {

        /**
         * 关联需求序号
         */
        private Integer requirementSeq;

        /**
         * 不确定性类型：MISSING / AMBIGUOUS / CONFLICT
         */
        private String type;

        /**
         * 原文依据引文
         */
        private String quote;

        /**
         * 受影响的用例序号列表
         */
        private List<Integer> affectedCaseSeqs;
    }
}
