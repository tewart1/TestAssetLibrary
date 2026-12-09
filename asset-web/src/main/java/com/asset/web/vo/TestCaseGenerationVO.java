package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 测试用例生成结果 = 最近一次执行摘要 + 当前生效草稿。
 */
@Data
public class TestCaseGenerationVO {

    /**
     * 文档版本 id
     */
    private Long versionId;

    /**
     * 最近一次生成状态：SUCCESS / FAILED，从未生成为 null
     */
    private String status;

    /**
     * 使用的测试规范 id
     */
    private Long testSkillId;

    /**
     * 使用的测试规范版本号
     */
    private Integer testSkillVersion;

    /**
     * 生成使用的模型名
     */
    private String model;

    /**
     * 生成提示词版本
     */
    private Integer promptVersion;

    /**
     * 草稿总数（生成时统计）
     */
    private Integer caseCount;

    /**
     * 最近一次失败原因
     */
    private String errorMessage;

    /**
     * 生成耗时毫秒
     */
    private Long durationMs;

    /**
     * 生成时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime generationTime;

    /**
     * 当前生效的草稿列表
     */
    private List<TestCaseDraftVO> drafts;
}
