package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * test_skill 表映射。测试规范只增版本，旧记录不可改，is_latest 表达是否最新版本。
 */
@Data
public class TestSkillEntity {

    private Long id;

    private String name;

    private String description;

    /** ACTIVE / INACTIVE */
    private String status;

    /** JSON 字符串，固定结构由业务层序列化 */
    private String contentJson;

    private Integer versionNo;

    /** 1 最新 / 0 历史 */
    private Integer isLatest;

    private Long createBy;

    private LocalDateTime createTime;
}
