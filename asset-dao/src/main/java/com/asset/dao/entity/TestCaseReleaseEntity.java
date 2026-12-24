package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * test_case_release 表映射。正式发布批次一次发布一条，只增不改；
 * 当前生效批次 = 同 document_version_id 下 release_no 最大者（派生，不存标记）。
 */
@Data
public class TestCaseReleaseEntity {

    private Long id;

    private Long documentVersionId;

    /** 版本内发布序号，从 1 起 */
    private Integer releaseNo;

    /** 授权本次发布的审核记录 id（必须 APPROVED），唯一键兜底重复发布 */
    private Long reviewRecordId;

    /** 发布时草稿集 SHA-256 指纹，须与审核记录一致 */
    private String draftFingerprint;

    /** 本批次正式用例数（不含被驳回草稿） */
    private Integer caseCount;

    private Long createBy;

    private LocalDateTime createTime;
}