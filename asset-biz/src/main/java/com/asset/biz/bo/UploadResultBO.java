package com.asset.biz.bo;

import lombok.Data;

/**
 * 上传结果 BO。判重命中时 deduplicated = true 且携带既有版本；
 * notice 为预留字段：跨文档相同已改为拒绝（DOCUMENT_CONTENT_DUPLICATED），不再填充。
 */
@Data
public class UploadResultBO {

    /**
     * 文档版本 id
     */
    private Long versionId;

    /**
     * 逻辑文档 id
     */
    private Long documentId;

    /**
     * 版本号
     */
    private Integer versionNo;

    /**
     * 是否判重命中（true 表示未创建新版本）
     */
    private boolean deduplicated;

    /**
     * 判重原因：IDENTICAL_FILE / CONTENT_UNCHANGED，未判重命中为 null
     */
    private String reason;

    /**
     * 结果说明
     */
    private String message;

    /**
     * 预留提示字段
     */
    private String notice;
}
