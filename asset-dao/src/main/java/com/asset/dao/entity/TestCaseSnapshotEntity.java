package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * test_case_snapshot 表映射。正式用例快照发布时复制自草稿，只增不改；
 * 需求关联两条腿：requirement_item_id 供程序化追溯，seq/标题/引文快照供上游条目替换后自证依据。
 */
@Data
public class TestCaseSnapshotEntity {

    private Long id;

    /** 归属发布批次 id */
    private Long releaseId;

    /** 所属文档版本 id（冗余，便于按版本直查） */
    private Long documentVersionId;

    /** 沿用草稿版本内序号，展示为 C{seq}；驳回跳号属正常 */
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

    /** 关联需求条目 id（结构化追溯） */
    private Long requirementItemId;

    /** 关联需求 version 内 seq 快照 */
    private Integer requirementSeq;

    /** 关联需求标题快照 */
    private String requirementTitle;

    /** 关联需求原文引文快照 */
    private String requirementQuote;

    /** 关联需求来源块 id */
    private String requirementBlockId;

    private LocalDateTime createTime;
}