package com.asset.biz.ai;

import com.asset.biz.bo.RequirementBO;
import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.config.ExtractionProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * asset-ai 用例生成 HTTP 客户端。只负责传输与异常转译；业务复核在 TestCaseDraftService。
 */
@Component
public class AiGenerateCasesClient {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final ExtractionProperties properties;
    private final HttpClient http;

    /** 使用 1.2 同一个 asset-ai 地址配置，超时风格保持一致 */
    public AiGenerateCasesClient(ExtractionProperties properties) {
        this.properties = properties;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /** 同步调用用例生成接口；连接可用性、HTTP 失败、返回体解析分别转译错误码 */
    public AiTestCaseGenerationResult generate(Long versionId,
                                               List<RequirementBO> requirements,
                                               TestSkillBO skill) {
        String body;
        try {
            // 只发 asset-ai 契约字段；create_time 等 BO 内部字段（含 Java8 时间类型）不进 AI 请求体
            Map<String, Object> testSkill = Map.of(
                    "name", skill.getName() == null ? "" : skill.getName(),
                    "version_no", skill.getVersionNo(),
                    "content", skill.getContent());
            body = MAPPER.writeValueAsString(Map.of(
                    "version_id", versionId,
                    "requirements", requirements,
                    "test_skill", testSkill));
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "用例生成请求序列化失败：" + e.getMessage());
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.getBaseUrl() + "/generate-cases"))
                .timeout(Duration.ofMillis(properties.getTimeoutMs()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new BizException(ErrorCodes.AI_SERVICE_UNAVAILABLE,
                    "AI 生成服务不可用（请确认 asset-ai 已启动）：" + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCodes.AI_SERVICE_UNAVAILABLE, "用例生成调用被中断");
        }

        if (response.statusCode() != 200) {
            throw new BizException(ErrorCodes.CASE_GENERATION_FAILED,
                    "测试用例生成失败：" + errorMessageOf(response.body()));
        }
        try {
            return MAPPER.readValue(response.body(), AiTestCaseGenerationResult.class);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.CASE_GENERATION_RESULT_INVALID,
                    "AI 服务返回无法解析：" + e.getMessage());
        }
    }

    /** 读取失败返回体的 message 字段；解析不了就截断原文 */
    private String errorMessageOf(String responseBody) {
        try {
            JsonNode node = MAPPER.readTree(responseBody);
            if (node.hasNonNull("message")) {
                return node.get("message").asText();
            }
        } catch (JsonProcessingException ignored) {
            // 落回原文截断
        }
        return responseBody == null ? "未知错误"
                : responseBody.substring(0, Math.min(responseBody.length(), 500));
    }
}
