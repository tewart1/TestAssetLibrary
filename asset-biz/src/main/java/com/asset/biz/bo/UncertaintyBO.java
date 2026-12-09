package com.asset.biz.bo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 不确定性条目 BO。type 取值 MISSING / AMBIGUOUS / CONFLICT，quote 为原文依据。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UncertaintyBO {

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
