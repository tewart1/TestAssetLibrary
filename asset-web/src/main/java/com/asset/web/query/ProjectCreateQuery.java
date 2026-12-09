package com.asset.web.query;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import lombok.Data;

/**
 * 新建项目入参。
 */
@Data
public class ProjectCreateQuery {

    /** 项目名 */
    private String name;

    /** 项目描述 */
    private String description;

    /**
     * 入参校验：不合法直接抛 PARAM_INVALID，由全局异常收口返回失败信息。
     */
    public void check() {
        if (name == null || name.isBlank()) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "项目名不能为空");
        }
        if (name.length() > 128) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "项目名不能超过 128 字符");
        }
        if (description != null && description.length() > 512) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "描述不能超过 512 字符");
        }
    }
}
