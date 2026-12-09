package com.asset.web.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 文档列表项（前端选择"已有文档"用）。
 */
@Data
public class DocumentVO {

    /**
     * 文档 id
     */
    private Long id;

    /**
     * 文档名
     */
    private String name;

    /**
     * 创建时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;
}
