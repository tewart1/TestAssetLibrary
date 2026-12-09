package com.asset.web.vo;

import lombok.Data;

/**
 * 上传返回体（PRD 1.1.1）：判重命中时 deduplicated = true，
 * 前端据 versionId 引导至已有版本，避免用户误以为上传失败。
 */
@Data
public class UploadResultVO {

    /**
     * 版本 id
     */
    private Long versionId;

    /**
     * 文档 id
     */
    private Long documentId;

    /**
     * 版本号，从 1 起
     */
    private Integer versionNo;

    /**
     * 是否判重命中（未创建新版本）
     */
    private boolean deduplicated;

    /**
     * 判重命中原因：IDENTICAL_FILE / CONTENT_UNCHANGED
     */
    private String reason;

    /**
     * 结果说明，可直接展示
     */
    private String message;

    /**
     * 附加提示
     */
    private String notice;
}
