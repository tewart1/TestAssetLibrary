package com.asset.web.query;

import lombok.Data;

/**
 * 测试规范创建 / 编辑入参。prompt 留空表示使用系统默认提示词。
 */
@Data
public class TestSkillSaveQuery {

    private String name;

    private String description;

    private String prompt;

    /** 校验名称 / 说明的非空与长度上限；返回错误串，null 表示通过 */
    public String checkQuery() {
        if (name == null || name.isBlank()) {
            return "测试规范名称不能为空";
        }
        if (name.length() > 128) {
            return "测试规范名称不能超过 128 字符";
        }
        if (description != null && description.length() > 512) {
            return "测试规范说明不能超过 512 字符";
        }
        return null;
    }
}
