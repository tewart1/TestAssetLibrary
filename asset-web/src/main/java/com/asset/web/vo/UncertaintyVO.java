package com.asset.web.vo;

import lombok.Data;

/**
 * 不确定性条目。
 */
@Data
public class UncertaintyVO {

    /**
     * 不确定性类型：MISSING / AMBIGUOUS / CONFLICT
     */
    private String type;

    /**
     * 不确定性描述
     */
    private String description;

    /**
     * 指向来源原文的逐字引文
     */
    private String quote;
}
