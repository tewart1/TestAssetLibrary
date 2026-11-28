package com.asset.biz.ai;

import lombok.Data;

import java.util.List;

/** POST /extract 成功返回体。字段 snake_case，由客户端 ObjectMapper 统一映射 */
@Data
public class AiExtractionResult {

    private Long versionId;

    private String model;

    private Integer promptVersion;

    private List<AiBlock> blocks;

    private List<AiRequirement> requirements;
}
