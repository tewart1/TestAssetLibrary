package com.asset.web.query;

import lombok.Data;

/**
 * 新建项目入参。
 */
@Data
public class ProjectCreateQuery {

    /**
     * 项目名
     */
    private String name;

    /**
     * 项目描述
     */
    private String description;

    /**
     * 入参校验（Controller 调用，返回错误信息，null 表示通过）。
     *
     * @return 错误信息，null 表示通过
     */
    public String check() {
        if (name == null || name.isBlank()) {
            return "参数错误，项目名不能为空";
        }
        if (name.length() > 128) {
            return "参数错误，项目名不能超过 128 字符";
        }
        if (description != null && description.length() > 512) {
            return "参数错误，描述不能超过 512 字符";
        }
        return null;
    }
}
