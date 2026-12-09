package com.asset.biz.bo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 版本列表项 BO：仅展示字段，不含哈希等内部契约值。
 */
@Data
public class DocumentVersionBO {

    /**
     * 文档版本 id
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
     * 文档来源说明
     */
    private String source;

    /**
     * 创建人
     */
    private Long createBy;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
