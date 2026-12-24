package com.asset.biz.ai;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.config.ExtractionProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * asset-ai HTTP 客户端。JDK HttpClient，不引入额外依赖。
 * 只负责传输与异常转译；结果的业务复核在 RequirementExtractionService。
 */
@Component
@RequiredArgsConstructor
public class AiExtractionClient {

    /**
     * JSON 序列化和反序列化工具
     *
     * setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
     * 设置属性命名策略为下划线风格（snake_case）。
     * 效果：Java 字段 userName 在 JSON 里会变成 user_name，反序列化时 user_name 也能映射回 userName。
     *
     * configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
     * 反序列化时遇到 JSON 里多出来的未知字段不报错，直接忽略
     */
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final ExtractionProperties properties;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();;

    /**
     * 同步调用提取管道。三种失败转译：
     * 连接失败 / 超时 → AI_SERVICE_UNAVAILABLE；
     * 服务端 4xx/5xx（管道整体失败）→ EXTRACTION_FAILED；
     * 200 但返回体不可解析 → EXTRACTION_RESULT_INVALID。
     */
    public AiExtractionResult extract(Long versionId, String fileType, String text) {
        String body;
        // 序列化请求体 把map变成json字符串
        try {
            body = MAPPER.writeValueAsString(Map.of(
                    "version_id", versionId, "file_type", fileType, "text", text));
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "提取请求序列化失败：" + e.getMessage());
        }
        /**
         * URI.create(properties.getBaseUrl() + "/extract")
         * 拼出一个完整的请求 URL，并解析成 java.net.URI 对象，作为 HttpRequest.newBuilder(...) 的参数（即请求的目标地址）。
         *
         * HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)
         * String → UTF-8 字节，作为请求体发送给 AI 服务。
         */
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.getBaseUrl() + "/extract"))
                .timeout(Duration.ofMillis(properties.getTimeoutMs()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            /**
             * HttpClient.send 是同步阻塞调用：发请求、等响应，直到收到完整响应才返回 HttpResponse
             * HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8) UTF-8 字节 → String，作为响应体
             */
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new BizException(ErrorCodes.AI_SERVICE_UNAVAILABLE,
                    "AI 提取服务不可用（请确认 asset-ai 已启动）：" + e.getMessage());
        } catch (InterruptedException e) {
            // 中断信号被捕获后消失，需要重新设置中断状态
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCodes.AI_SERVICE_UNAVAILABLE, "AI 提取调用被中断");
        }

        if (response.statusCode() != 200) {
            throw new BizException(ErrorCodes.EXTRACTION_FAILED,
                    "需求提取失败：" + errorMessageOf(response.body()));
        }
        try {
            // 把 HTTP 响应体里的 JSON 字符串反序列化成 AiExtractionResult 对象并返回
            return MAPPER.readValue(response.body(), AiExtractionResult.class);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.EXTRACTION_RESULT_INVALID,
                    "AI 服务返回无法解析：" + e.getMessage());
        }
    }

    /** 失败返回体约定 {"message": "..."}；解析不了就截断原文，保证错误可诊断 */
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
