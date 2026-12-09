package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 测试规范配置展示。纯提示词模式：prompt 供前端编辑回填，留空使用系统默认。
 */
@Data
public class TestSkillVO {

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
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;

    /**
     * 自定义提示词正文；空值表示使用系统默认提示词
     */
    private String prompt;
}
