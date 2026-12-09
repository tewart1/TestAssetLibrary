package com.asset.web.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 不确定性条目。type: MISSING / AMBIGUOUS / CONFLICT */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UncertaintyVO {

    /** 不确定性类型：MISSING / AMBIGUOUS / CONFLICT */
    private String type;

    /** 不确定性描述 */
    private String description;

    /** 指向来源原文的逐字引文 */
    private String quote;
}
