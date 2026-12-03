package com.asset.web.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 测试规范配置展示。纯提示词模式：prompt 供前端编辑回填，留空使用系统默认。
 */
@Data
@Builder
public class TestSkillVO {

    private Long id;

    private String name;

    private String description;

    private String status;

    private Integer versionNo;

    private LocalDateTime createTime;

    /** 自定义提示词正文；空值表示使用系统默认提示词 */
    private String prompt;
}
