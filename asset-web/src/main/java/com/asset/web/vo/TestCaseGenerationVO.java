package com.asset.web.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 测试用例生成结果 = 最近一次执行摘要 + 当前生效草稿。
 */
@Data
@Builder
public class TestCaseGenerationVO {

    private Long versionId;

    private String status;

    private Long testSkillId;

    private Integer testSkillVersion;

    private String model;

    private Integer promptVersion;

    private Integer caseCount;

    private String errorMessage;

    private Long durationMs;

    private LocalDateTime generationTime;

    private List<TestCaseDraftVO> drafts;
}
