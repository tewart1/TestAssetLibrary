package com.asset.web.common;

import com.asset.biz.common.ErrorCodes;
import lombok.Data;

/**
 * 统一返回包装。code = SUCCESS 表示成功，其余为业务错误码，message 可直接展示。
 */
@Data
public class ServiceResult<T> {

    private String code;

    private String message;

    private T data;

    /** 成功包装：code = SUCCESS，携带业务数据 */
    public static <T> ServiceResult<T> ok(T data) {
        ServiceResult<T> result = new ServiceResult<>();
        result.setCode(ErrorCodes.SUCCESS);
        result.setMessage("ok");
        result.setData(data);
        return result;
    }

    /** 失败包装：data 为 null，message 可直接展示给用户 */
    public static <T> ServiceResult<T> fail(String code, String message) {
        ServiceResult<T> result = new ServiceResult<>();
        result.setCode(code);
        result.setMessage(message);
        return result;
    }
}
