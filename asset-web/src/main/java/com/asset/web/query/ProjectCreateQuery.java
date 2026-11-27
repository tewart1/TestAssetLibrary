package com.asset.web.query;

import lombok.Data;

/**
 * 新建项目入参。
 */
@Data
public class ProjectCreateQuery {

    private String name;

    private String description;

    /** 校验项目名 / 描述的非空与长度上限；返回错误串，null 表示通过 */
    public String checkQuery() {
        if (name == null || name.isBlank()) {
            return "项目名不能为空";
        }
        if (name.length() > 128) {
            return "项目名不能超过 128 字符";
        }
        if (description != null && description.length() > 512) {
            return "描述不能超过 512 字符";
        }
        return null;
    }
}
