package com.asset.biz.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 测试用例草稿分页查询结果 BO：最近一次生成执行摘要 + 当前页草稿。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TestCaseDraftPageBO {

    /** 文档版本 id */
    private Long versionId;

    /** 最近一次生成状态：SUCCESS / FAILED / null（从未生成） */
    private String status;

    /** 使用的测试规范 id */
    private Long testSkillId;

    /** 使用的测试规范版本号 */
    private Integer testSkillVersion;

    /** 生成使用的模型名 */
    private String model;

    /** 生成提示词版本 */
    private Integer promptVersion;

    /** 草稿总数（生成时统计） */
    private Integer caseCount;

    /** 最近一次失败原因 */
    private String errorMessage;

    /** 生成耗时毫秒 */
    private Long durationMs;

    /** 生成时间 */
    private LocalDateTime generationTime;

    /** 当前页草稿 */
    private PageBO<TestCaseDraftBO> page;
}
