package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 版本列表项：仅展示字段，不含哈希等内部契约值。
 */
@Data
public class DocumentVersionVO {

    /**
     * 版本 id
     */
    private Long versionId;

    /**
     * 版本号，从 1 起
     */
    private Integer versionNo;

    /**
     * 文件类型（后缀）
     */
    private String fileType;

    /**
     * 文件大小（字节）
     */
    private Long fileSize;

    /**
     * 原始文件名
     */
    private String originalFilename;

    /**
     * 来源
     */
    private String source;

    /**
     * 上传人 id
     */
    private Long createBy;

    /**
     * 创建时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;
}
