package com.asset.biz.bo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 测试规范 skill BO。纯提示词模式：content 只含 prompt，页面可创建 / 编辑。
 */
@Data
public class TestSkillBO {

    /**
     * 测试规范 id
     */
    private Long id;

    /**
     * 测试规范名称
     */
    private String name;

    /**
     * 测试规范说明
     */
    private String description;

    /**
     * 状态：ACTIVE / DISABLED
     */
    private String status;

    /**
     * 版本号，从 1 起
     */
    private Integer versionNo;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 提示词内容
     */
    private TestSkillContent content;

    /**
     * 测试规范内容 BO
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TestSkillContent {

        /**
         * 自定义提示词正文；空值表示生成时使用系统默认提示词，输出契约由 asset-ai 强制追加
         */
        private String prompt;
    }
}
