package com.asset.biz.ai;

import lombok.Data;

import java.util.List;

/** POST /generate-cases 成功返回体。字段 snake_case，由客户端 ObjectMapper 统一映射。 */
@Data
public class AiTestCaseGenerationResult {

    private Long versionId;

    private String model;

    private Integer promptVersion;

    private List<AiTestCaseDraft> cases;
}
