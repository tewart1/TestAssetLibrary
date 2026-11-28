package com.asset.biz.common;

/**
 * 对外错误码。与前端约定：SUCCESS 之外的 code 均表示业务失败，message 可直接展示。
 */
public final class ErrorCodes {

    public static final String SUCCESS = "SUCCESS";

    public static final String PARAM_INVALID = "PARAM_INVALID";
    public static final String PROJECT_NOT_FOUND = "PROJECT_NOT_FOUND";
    public static final String PROJECT_NAME_DUPLICATED = "PROJECT_NAME_DUPLICATED";
    public static final String DOCUMENT_NOT_FOUND = "DOCUMENT_NOT_FOUND";
    public static final String DOCUMENT_NAME_DUPLICATED = "DOCUMENT_NAME_DUPLICATED";
    public static final String DOCUMENT_CONTENT_DUPLICATED = "DOCUMENT_CONTENT_DUPLICATED";
    public static final String PROJECT_NOT_EMPTY = "PROJECT_NOT_EMPTY";

    public static final String FILE_EMPTY = "FILE_EMPTY";
    public static final String FILE_TOO_LARGE = "FILE_TOO_LARGE";
    public static final String FILE_TYPE_UNSUPPORTED = "FILE_TYPE_UNSUPPORTED";
    public static final String FILE_CONTENT_MISMATCH = "FILE_CONTENT_MISMATCH";
    public static final String ENCODING_INVALID = "ENCODING_INVALID";
    public static final String PARSE_FAILED = "PARSE_FAILED";

    public static final String TOS_UPLOAD_FAILED = "TOS_UPLOAD_FAILED";
    public static final String VERSION_CONFLICT = "VERSION_CONFLICT";
    public static final String SYSTEM_ERROR = "SYSTEM_ERROR";

    // 1.2 结构化需求
    public static final String VERSION_NOT_FOUND = "VERSION_NOT_FOUND";
    public static final String EXTRACTION_VERSION_UNSUPPORTED = "EXTRACTION_VERSION_UNSUPPORTED";
    public static final String AI_SERVICE_UNAVAILABLE = "AI_SERVICE_UNAVAILABLE";
    public static final String EXTRACTION_FAILED = "EXTRACTION_FAILED";
    public static final String EXTRACTION_RESULT_INVALID = "EXTRACTION_RESULT_INVALID";

    /** 常量类，禁实例化 */
    private ErrorCodes() {
    }
}
