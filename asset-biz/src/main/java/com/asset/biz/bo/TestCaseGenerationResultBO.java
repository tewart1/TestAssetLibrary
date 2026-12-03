package com.asset.biz.bo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 测试用例生成结果 = 最近一次执行摘要 + 当前生效草稿。
 * 从未生成过时执行摘要字段为 null、drafts 为空列表。
 */
@Data
@Builder
public class TestCaseGenerationResultBO {

    private Long versionId;

    /** SUCCESS / FAILED，从未生成过为 null */
    private String status;

    private Long testSkillId;

    private Integer testSkillVersion;

    private String model;

    private Integer promptVersion;

    private Integer caseCount;

    private String errorMessage;

    private Long durationMs;

    private LocalDateTime generationTime;

    private List<TestCaseDraftBO> drafts;
}
