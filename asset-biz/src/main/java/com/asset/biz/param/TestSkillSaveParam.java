package com.asset.biz.param;

import lombok.Data;

/**
 * 测试规范创建 / 编辑入参。prompt 留空表示生成时使用系统默认提示词，
 * 输出字段契约由 asset-ai 代码强制追加，提示词无法改变。
 */
@Data
public class TestSkillSaveParam {

    /**
     * 测试规范名称（必填，1-128 字）
     */
    private String name;

    /**
     * 测试规范说明（可选，最长 512 字）
     */
    private String description;

    /**
     * 自定义提示词（可选，留空使用系统默认提示词）
     */
    private String prompt;
}
