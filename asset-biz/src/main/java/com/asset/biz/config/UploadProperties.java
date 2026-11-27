package com.asset.biz.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 上传阈值（PRD 1.1.6）。入口 multipart 上限在 application.yml，
 * 此处按格式细分。parse-timeout-ms 当前未启用强制超时（文件可信、毫秒级解析），仅保留配置位。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.upload")
public class UploadProperties {

    private long maxSizeMdTxt = 20_971_520L;

    private long maxSizeDocx = 10_485_760L;

    private long parseTimeoutMs = 10_000L;
}
