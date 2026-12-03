package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * test_case_draft 表映射。重跑生成 = 事务内整版本替换，无 deleted；
 * update_time 记录最后一次替换时间。
 */
@Data
public class TestCaseDraftEntity {

    private Long id;

    private Long documentVersionId;

    /** 版本内序号，从 1 起，展示为 C{seq} */
    private Integer seq;

    private String title;

    /** JSON 字符串数组 */
    private String preconditions;

    /** JSON 字符串数组 */
    private String steps;

    private String expectedResult;

    /** P0 / P1 / P2 / P3 */
    private String priority;

    /** 正常 / 异常 / 边界 / 回归 */
    private String caseType;

    /** JSON 字符串数组 */
    private String riskPoints;

    /** 关联需求 requirement_item.seq */
    private Integer requirementSeq;

    /** 关联需求标题快照 */
    private String requirementTitle;

    /** 关联需求原文引文快照 */
    private String requirementQuote;

    /** 关联需求来源块 id */
    private String requirementBlockId;

    private Long createBy;

    private LocalDateTime createTime;

    private Long updateBy;

    private LocalDateTime updateTime;
}
