package com.asset.web.query;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import lombok.Data;

/**
 * 上传入参（multipart 表单字段）。
 */
@Data
public class DocumentUploadQuery {

    /** 所属项目 id */
    private Long projectId;

    /** 上传意图：NEW_DOCUMENT / NEW_VERSION */
    private String intent;

    /** 逻辑文档 id（NEW_VERSION 必填） */
    private Long documentId;

    /** 逻辑文档名（NEW_DOCUMENT 必填） */
    private String documentName;

    /** 文档来源说明 */
    private String source;

    /**
     * 入参校验：校验意图与必填字段组合（新建要文档名，新版本要文档 id），
     * 不合法直接抛 PARAM_INVALID，由全局异常收口返回失败信息。
     */
    public void check() {
        if (projectId == null) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "projectId 不能为空");
        }
        if (!"NEW_DOCUMENT".equals(intent) && !"NEW_VERSION".equals(intent)) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "intent 必须为 NEW_DOCUMENT 或 NEW_VERSION");
        }
        if ("NEW_DOCUMENT".equals(intent)) {
            if (documentName == null || documentName.isBlank()) {
                throw new BizException(ErrorCodes.PARAM_INVALID, "新建逻辑文档必须提供 documentName");
            }
            if (documentName.length() > 255) {
                throw new BizException(ErrorCodes.PARAM_INVALID, "documentName 不能超过 255 字符");
            }
        } else if (documentId == null) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "上传新版本必须提供 documentId");
        }
    }
}
