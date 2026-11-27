package com.asset.web.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 项目列表 / 新建返回项。
 */
@Data
@Builder
public class ProjectVO {

    private Long id;

    private String name;

    private String description;

    private LocalDateTime createTime;
}
