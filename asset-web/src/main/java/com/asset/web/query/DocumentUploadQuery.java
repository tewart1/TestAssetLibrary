package com.asset.web.query;

import lombok.Data;

/**
 * 上传入参（multipart 表单字段）。沿用 checkQuery() 约定：返回错误串，null 表示通过。
 */
@Data
public class DocumentUploadQuery {

    private Long projectId;

    /** NEW_DOCUMENT / NEW_VERSION */
    private String intent;

    private Long documentId;

    private String documentName;

    private String source;

    /** 校验意图与必填字段组合（新建要文档名，新版本要文档 id）；返回错误串，null 表示通过 */
    public String checkQuery() {
        if (projectId == null) {
            return "projectId 不能为空";
        }
        if (!"NEW_DOCUMENT".equals(intent) && !"NEW_VERSION".equals(intent)) {
            return "intent 必须为 NEW_DOCUMENT 或 NEW_VERSION";
        }
        if ("NEW_DOCUMENT".equals(intent)) {
            if (documentName == null || documentName.isBlank()) {
                return "新建逻辑文档必须提供 documentName";
            }
            if (documentName.length() > 255) {
                return "documentName 不能超过 255 字符";
            }
        } else if (documentId == null) {
            return "上传新版本必须提供 documentId";
        }
        return null;
    }
}
