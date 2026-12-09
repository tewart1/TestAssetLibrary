package com.asset.biz.param;

import lombok.Data;

/**
 * 上传入参（Query → Param 链的业务侧）。content 为原始字节，
 * raw_sha256 必须在解码为字符串之前计算，故此处不做任何转换。
 */
@Data
public class DocumentUploadParam {

    /**
     * 所属项目 id
     */
    private Long projectId;

    /**
     * 上传意图：NEW_DOCUMENT / NEW_VERSION
     */
    private UploadIntent intent;

    /**
     * 逻辑文档 id（NEW_VERSION 必填）
     */
    private Long documentId;

    /**
     * 逻辑文档名（NEW_DOCUMENT 必填）
     */
    private String documentName;

    /**
     * 文档来源说明
     */
    private String source;

    /**
     * 原始文件名
     */
    private String originalFilename;

    /**
     * 文件原始字节
     */
    private byte[] content;
}
