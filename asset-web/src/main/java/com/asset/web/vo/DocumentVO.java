package com.asset.web.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 文档列表项（前端选择"已有文档"用）。
 */
@Data
@Builder
public class DocumentVO {

    private Long id;

    private String name;

    private LocalDateTime createTime;
}
