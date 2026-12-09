package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 提取结果 = 最近一次执行摘要 + 当前生效需求条目。
 * status 为 null 表示从未提取；FAILED 时 requirements 仍为上一次成功结果（可能为空）。
 */
@Data
public class ExtractionResultVO {

    /**
     * 文档版本 id
     */
    private Long versionId;

    /**
     * 最近一次提取状态：SUCCESS / FAILED，从未提取为 null
     */
    private String status;

    /**
     * 提取使用的模型名
     */
    private String model;

    /**
     * 提取提示词版本
     */
    private Integer promptVersion;

    /**
     * 文档分块数
     */
    private Integer blockCount;

    /**
     * 提取出的需求数
     */
    private Integer requirementCount;

    /**
     * 最近一次失败原因
     */
    private String errorMessage;

    /**
     * 提取耗时毫秒
     */
    private Long durationMs;

    /**
     * 提取时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime extractionTime;

    /**
     * 当前生效的需求条目
     */
    private List<RequirementVO> requirements;
}
