package com.asset.web.common;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * 全局异常收口（有意偏离参考项目的逐 Controller try-catch）。
 * 返回结构与正常路径一致，对前端完全兼容。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 可预期的业务失败：透传错误码与用户文案，记 warn 不记堆栈 */
    @ExceptionHandler(BizException.class)
    public ServiceResult<Void> handleBiz(BizException e) {
        log.warn("业务失败: code={}, message={}", e.getCode(), e.getMessage());
        return ServiceResult.fail(e.getCode(), e.getMessage());
    }

    /** multipart 入口硬上限（20MB），先于业务按格式细分触发 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ServiceResult<Void> handleMaxUpload(MaxUploadSizeExceededException e) {
        return ServiceResult.fail(ErrorCodes.FILE_TOO_LARGE, "文件超过入口大小上限（20MB）");
    }

    /** 参数绑定 / 缺失 / 类型错误统一收口为 PARAM_INVALID */
    @ExceptionHandler({BindException.class, MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class, MethodArgumentTypeMismatchException.class})
    public ServiceResult<Void> handleBadRequest(Exception e) {
        return ServiceResult.fail(ErrorCodes.PARAM_INVALID, "请求参数不合法：" + e.getMessage());
    }

    /** 未预期异常：完整堆栈只进日志，对外仅返回模糊提示，不泄露内部细节 */
    @ExceptionHandler(Exception.class)
    public ServiceResult<Void> handleUnknown(Exception e) {
        log.error("未预期异常", e);
        return ServiceResult.fail(ErrorCodes.SYSTEM_ERROR, "系统繁忙，请稍后重试");
    }
}
