package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 版本列表项。
 */
@Data
@Builder
public class DocumentVersionVO {

    private Long versionId;

    private Integer versionNo;

    private String fileType;

    private Long fileSize;

    private String originalFilename;

    private String source;

    private Long createBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;
}
