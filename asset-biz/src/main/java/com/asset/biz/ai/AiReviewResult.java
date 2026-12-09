package com.asset.biz.ai;

import lombok.Data;

/**
 * asset-ai 评审返回体。整体失败转 422，Java 侧落 FAILED 执行记录。
 */
@Data
public class AiReviewResult {

    private Long versionId;

    private String model;

    private Integer promptVersion;

    /** Agent 工具调用步数，观测用 */
    private Integer toolStepCount;

    private AiReviewReport report;
}
