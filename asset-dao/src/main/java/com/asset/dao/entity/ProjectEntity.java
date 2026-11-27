package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * project 表映射。owner_id 仅表达归属事实，当前不做权限校验。
 */
@Data
public class ProjectEntity {

    private Long id;

    private String name;

    private String description;

    private Long ownerId;

    private Long createBy;

    private LocalDateTime createTime;

    private Long updateBy;

    private LocalDateTime updateTime;

    /** 0 正常 / 1 删除 */
    private Integer deleted;
}
