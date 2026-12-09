package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 结构化需求分页查询结果 VO：最近一次提取执行摘要 + 当前页需求条目。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RequirementPageVO {

    /** 文档版本 id */
    private Long versionId;

    /** SUCCESS / FAILED，从未提取为 null */
    private String status;

    /** 提取使用的模型名 */
    private String model;

    /** 提取提示词版本 */
    private Integer promptVersion;

    /** 文档分块数 */
    private Integer blockCount;

    /** 提取出的需求数 */
    private Integer requirementCount;

    /** 最近一次失败原因 */
    private String errorMessage;

    /** 提取耗时毫秒 */
    private Long durationMs;

    /** 提取时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime extractionTime;

    /** 当前页需求条目 */
    private PageVO<RequirementVO> page;
}
