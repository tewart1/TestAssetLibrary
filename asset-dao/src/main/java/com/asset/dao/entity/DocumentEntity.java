package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * document 表映射。同名唯一性由应用层查重保证，deleted 不纳入唯一键。
 */
@Data
public class DocumentEntity {

    private Long id;

    private Long projectId;

    private String name;

    private Long createBy;

    private LocalDateTime createTime;

    private Long updateBy;

    private LocalDateTime updateTime;

    /** 0 正常 / 1 删除 */
    private Integer deleted;
}
