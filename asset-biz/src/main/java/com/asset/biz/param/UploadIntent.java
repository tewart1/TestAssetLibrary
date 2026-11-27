package com.asset.biz.param;

/**
 * 上传意图：版本链确定性建立的前提（PRD 1.1.0）。
 */
public enum UploadIntent {

    /** 新建逻辑文档 */
    NEW_DOCUMENT,

    /** 为已有文档上传新版本 */
    NEW_VERSION
}
