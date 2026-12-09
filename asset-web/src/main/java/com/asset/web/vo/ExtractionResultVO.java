package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 提取结果 = 最近一次执行摘要 + 当前生效需求条目。
 * status 为 null 表示从未提取；FAILED 时 requirements 仍为上一次成功结果（可能为空）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExtractionResultVO {

    private Long versionId;

    private String status;

    private String model;

    private Integer promptVersion;

    private Integer blockCount;

    private Integer requirementCount;

    private String errorMessage;

    private Long durationMs;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime extractionTime;

    private List<RequirementVO> requirements;
}
