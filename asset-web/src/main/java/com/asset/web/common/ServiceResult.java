package com.asset.web.common;

import com.asset.biz.common.ErrorCodes;
import lombok.Data;

/**
 * 统一返回包装。code = SUCCESS 表示成功，其余为业务错误码，message 可直接展示。
 */
@Data
public class ServiceResult<T> {

    /**
     * 返回码，SUCCESS 表示成功
     */
    private String code;

    /**
     * 返回信息，可直接展示给用户
     */
    private String message;

    /**
     * 业务数据
     */
    private T data;

    /**
     * 成功包装：code = SUCCESS，携带业务数据。
     *
     * @param data 业务数据
     * @return 成功结果
     */
    public static <T> ServiceResult<T> success(T data) {
        ServiceResult<T> result = new ServiceResult<>();
        result.setCode(ErrorCodes.SUCCESS);
        result.setMessage("ok");
        result.setData(data);
        return result;
    }

    /**
     * 成功包装（success 别名）。
     *
     * @param data 业务数据
     * @return 成功结果
     */
    public static <T> ServiceResult<T> ok(T data) {
        return success(data);
    }

    /**
     * 失败包装（参数校验失败，code = PARAM_INVALID）：data 为 null，message 可直接展示给用户。
     *
     * @param message 失败原因
     * @return 失败结果
     */
    public static <T> ServiceResult<T> fail(String message) {
        return fail(ErrorCodes.PARAM_INVALID, message);
    }

    /**
     * 失败包装：data 为 null，message 可直接展示给用户。
     *
     * @param code    对外错误码，取值见 ErrorCodes
     * @param message 失败原因
     * @return 失败结果
     */
    public static <T> ServiceResult<T> fail(String code, String message) {
        ServiceResult<T> result = new ServiceResult<>();
        result.setCode(code);
        result.setMessage(message);
        return result;
    }
}
