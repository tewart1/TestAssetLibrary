package com.asset.biz.common;

/**
 * 业务异常：可预期的失败分支，message 面向用户。
 * 由全局异常处理器统一收口为 ServiceResult.fail，Controller 不逐个 try-catch。
 */
public class BizException extends RuntimeException {

    private final String code;

    /**
     * @param code    对外错误码，取值见 {@link ErrorCodes}
     * @param message 面向用户的失败原因，可直接展示
     */
    public BizException(String code, String message) {
        super(message);
        this.code = code;
    }

    /** 对外错误码，全局异常处理器据此组装 ServiceResult.fail */
    public String getCode() {
        return code;
    }
}
