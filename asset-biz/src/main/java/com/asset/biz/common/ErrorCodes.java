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

    // 1.3 测试用例草稿
    public static final String TEST_SKILL_NOT_FOUND = "TEST_SKILL_NOT_FOUND";
    public static final String TEST_SKILL_NAME_DUPLICATED = "TEST_SKILL_NAME_DUPLICATED";
    public static final String REQUIREMENT_NOT_EXTRACTED = "REQUIREMENT_NOT_EXTRACTED";
    public static final String CASE_GENERATION_VERSION_UNSUPPORTED = "CASE_GENERATION_VERSION_UNSUPPORTED";
    public static final String CASE_GENERATION_FAILED = "CASE_GENERATION_FAILED";
    public static final String CASE_GENERATION_RESULT_INVALID = "CASE_GENERATION_RESULT_INVALID";

    // 1.4 待审核与人工确认
    public static final String REVIEW_REPORT_VERSION_UNSUPPORTED = "REVIEW_REPORT_VERSION_UNSUPPORTED";
    public static final String CASE_DRAFT_NOT_GENERATED = "CASE_DRAFT_NOT_GENERATED";
    public static final String REVIEW_REPORT_FAILED = "REVIEW_REPORT_FAILED";
    public static final String REVIEW_REPORT_RESULT_INVALID = "REVIEW_REPORT_RESULT_INVALID";
    public static final String REVIEW_REPORT_OUTDATED = "REVIEW_REPORT_OUTDATED";
    public static final String REVIEW_SUBMIT_INVALID = "REVIEW_SUBMIT_INVALID";
    public static final String DRAFT_NOT_FOUND = "DRAFT_NOT_FOUND";
    public static final String DRAFT_FIELD_INVALID = "DRAFT_FIELD_INVALID";

    /** 常量类，禁实例化 */
    private ErrorCodes() {
    }
}
