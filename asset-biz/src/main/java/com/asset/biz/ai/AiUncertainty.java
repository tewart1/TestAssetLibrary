package com.asset.biz.ai;

import lombok.Data;

/** 不确定性条目，对应 asset-ai 契约。type: MISSING / AMBIGUOUS / CONFLICT */
@Data
public class AiUncertainty {

    private String type;

    private String description;

    /** 原文依据，必须是来源块内容子串 */
    private String quote;
}
