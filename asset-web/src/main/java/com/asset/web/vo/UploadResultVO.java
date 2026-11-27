package com.asset.web.vo;

import lombok.Builder;
import lombok.Data;

/**
 * 上传返回体（PRD 1.1.1）：判重命中时 deduplicated = true，
 * 前端据 versionId 引导至已有版本，避免用户误以为上传失败。
 */
@Data
@Builder
public class UploadResultVO {

    private Long versionId;

    private Long documentId;

    private Integer versionNo;

    private boolean deduplicated;

    private String reason;

    private String message;

    private String notice;
}
