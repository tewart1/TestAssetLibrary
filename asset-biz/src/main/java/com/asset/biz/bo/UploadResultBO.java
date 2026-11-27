package com.asset.biz.bo;

import lombok.Builder;
import lombok.Data;

/**
 * 上传结果。判重命中时 deduplicated = true 且携带既有版本；
 * notice 为预留字段：跨文档相同已改为拒绝（DOCUMENT_CONTENT_DUPLICATED），不再填充。
 */
@Data
@Builder
public class UploadResultBO {

    private Long versionId;

    private Long documentId;

    private Integer versionNo;

    private boolean deduplicated;

    /** IDENTICAL_FILE / CONTENT_UNCHANGED，未判重命中为 null */
    private String reason;

    private String message;

    private String notice;
}
