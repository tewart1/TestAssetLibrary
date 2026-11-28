package com.asset.biz.bo;

import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

/** 不确定性条目。type: MISSING / AMBIGUOUS / CONFLICT，quote 为原文依据 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UncertaintyBO {

    private String type;

    private String description;

    private String quote;
}
