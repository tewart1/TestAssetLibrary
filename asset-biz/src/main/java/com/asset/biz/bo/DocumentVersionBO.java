package com.asset.biz.bo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 版本列表项：仅展示字段，不含哈希等内部契约值。
 */
@Data
@Builder
public class DocumentVersionBO {

    private Long versionId;

    private Integer versionNo;

    private String fileType;

    private Long fileSize;

    private String originalFilename;

    private String source;

    private Long createBy;

    private LocalDateTime createTime;
}
