package com.asset.web.vo;

import lombok.Builder;
import lombok.Data;

/** 不确定性条目。type: MISSING / AMBIGUOUS / CONFLICT */
@Data
@Builder
public class UncertaintyVO {

    private String type;

    private String description;

    private String quote;
}
