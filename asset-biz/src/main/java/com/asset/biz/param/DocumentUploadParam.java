package com.asset.biz.param;

import lombok.Data;

/**
 * 上传入参（Query → Param 链的业务侧）。content 为原始字节，
 * raw_sha256 必须在解码为字符串之前计算，故此处不做任何转换。
 */
@Data
public class DocumentUploadParam {

    private Long projectId;

    private UploadIntent intent;

    /** NEW_VERSION 必填 */
    private Long documentId;

    /** NEW_DOCUMENT 必填 */
    private String documentName;

    private String source;

    private String originalFilename;

    private byte[] content;
}
