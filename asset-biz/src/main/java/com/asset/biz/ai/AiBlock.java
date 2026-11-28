package com.asset.biz.ai;

import lombok.Data;

import java.util.List;

/** asset-ai 返回的切块。行号 1-based 含端点，text 为逐字原文（定位契约见 chunker.py） */
@Data
public class AiBlock {

    private String blockId;

    private List<String> headingPath;

    private Integer lineStart;

    private Integer lineEnd;

    private String text;
}
