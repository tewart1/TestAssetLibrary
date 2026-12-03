package com.asset.biz.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 测试规范 skill 内部模型。纯提示词模式：content 只含 prompt，页面可创建 / 编辑。
 */
@Data
@Builder
public class TestSkillBO {

    private Long id;

    private String name;

    private String description;

    private String status;

    private Integer versionNo;

    private LocalDateTime createTime;

    private TestSkillContent content;

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class TestSkillContent {

        /** 自定义提示词正文；空值表示生成时使用系统默认提示词，输出契约由 asset-ai 强制追加 */
        private String prompt;
    }
}
