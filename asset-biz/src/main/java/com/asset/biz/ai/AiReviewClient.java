package com.asset.biz.ai;

import com.asset.biz.bo.RequirementBO;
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
 * asset-ai 评审 HTTP 客户端。只负责传输与异常转译；报告复核在 ReviewReportService。
 */
@Component
public class AiReviewClient {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final ExtractionProperties properties;
    private final HttpClient http;

    /** 使用 1.2/1.3 同一个 asset-ai 地址配置，超时风格保持一致 */
    public AiReviewClient(ExtractionProperties properties) {
        this.properties = properties;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /** 同步调用评审接口；连接可用性、HTTP 失败、返回体解析分别转译错误码 */
    public AiReviewResult review(Long versionId,
                                  String fileType,
                                  String text,
                                  List<RequirementBO> requirements,
                                  List<AiReviewCase> cases) {
        String body;
        try {
            // requirements 直接用 BO：其字段全部属于下游契约（seq/title/block_id/...），
            // 无时间字段无 JSR310 风险；用例侧经 AiReviewCase 裁剪，时间 / id 不外发
            body = MAPPER.writeValueAsString(Map.of(
                    "version_id", versionId,
                    "file_type", fileType,
                    "text", text,
                    "requirements", requirements,
                    "cases", cases));
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "评审请求序列化失败：" + e.getMessage());
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.getBaseUrl() + "/review-cases"))
                .timeout(Duration.ofMillis(properties.getTimeoutMs()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new BizException(ErrorCodes.AI_SERVICE_UNAVAILABLE,
                    "AI 评审服务不可用（请确认 asset-ai 已启动）：" + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCodes.AI_SERVICE_UNAVAILABLE, "用例评审调用被中断");
        }

        if (response.statusCode() != 200) {
            throw new BizException(ErrorCodes.REVIEW_REPORT_FAILED,
                    "测试用例评审失败：" + errorMessageOf(response.body()));
        }
        try {
            return MAPPER.readValue(response.body(), AiReviewResult.class);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.REVIEW_REPORT_RESULT_INVALID,
                    "AI 评审返回无法解析：" + e.getMessage());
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
