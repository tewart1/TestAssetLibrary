package com.asset.biz.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 1.2 AI 提取服务（asset-ai）连接配置。同步长超时：逐块 LLM 调用总耗时可达分钟级。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.extraction")
public class ExtractionProperties {

    /** asset-ai 服务地址，仅本机 */
    private String baseUrl = "http://127.0.0.1:8000";

    /** 单次提取请求超时（毫秒），默认 1 小时。逐块串行 LLM 调用，大文档总耗时可达分钟级甚至更久 */
    private long timeoutMs = 3_600_000L;
}
