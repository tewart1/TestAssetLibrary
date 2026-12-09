package com.asset.web.query;

import lombok.Data;

/**
 * 上传入参（multipart 表单字段）。
 */
@Data
public class DocumentUploadQuery {

    /**
     * 所属项目 id
     */
    private Long projectId;

    /**
     * 上传意图：NEW_DOCUMENT / NEW_VERSION
     */
    private String intent;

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
     * 入参校验（Controller 调用，返回错误信息，null 表示通过）：
     * 校验意图与必填字段组合（新建要文档名，新版本要文档 id）。
     *
     * @return 错误信息，null 表示通过
     */
    public String check() {
        if (projectId == null) {
            return "参数错误，projectId 不能为空";
        }
        if (!"NEW_DOCUMENT".equals(intent) && !"NEW_VERSION".equals(intent)) {
            return "参数错误，intent 必须为 NEW_DOCUMENT 或 NEW_VERSION";
        }
        if ("NEW_DOCUMENT".equals(intent)) {
            if (documentName == null || documentName.isBlank()) {
                return "参数错误，新建逻辑文档必须提供 documentName";
            }
            if (documentName.length() > 255) {
                return "参数错误，documentName 不能超过 255 字符";
            }
        } else if (documentId == null) {
            return "参数错误，上传新版本必须提供 documentId";
        }
        return null;
    }
}
