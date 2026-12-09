package com.asset.web.query;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import lombok.Data;

/**
 * 测试规范创建 / 编辑入参。prompt 留空表示使用系统默认提示词。
 */
@Data
public class TestSkillSaveQuery {

    /** 测试规范名称 */
    private String name;

    /** 测试规范说明 */
    private String description;

    /** 自定义提示词；留空表示使用系统默认 */
    private String prompt;

    /**
     * 入参校验：不合法直接抛 PARAM_INVALID，由全局异常收口返回失败信息。
     */
    public void check() {
        if (name == null || name.isBlank()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "测试规范名称不能为空");
        }
        if (name.length() > 128) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "测试规范名称不能超过 128 字符");
        }
        if (description != null && description.length() > 512) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "测试规范说明不能超过 512 字符");
        }
    }
}
