package com.asset.biz.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 火山 TOS 配置。凭证由环境变量注入，见 application.yml 的 tos.* 占位符。
 * @ConfigurationProperties(prefix = "tos") 把application.yml 里`tos.` 开头的所有键，自动映射到这个类的字段上 。
 */
@Data
@ConfigurationProperties(prefix = "tos")
public class TosProperties {

    /** 服务域名，如 tos-cn-beijing.volces.com，须与 bucket 所在地域一致 */
    private String endpoint;

    /** 地域，如 cn-beijing */
    private String region;

    private String accessKey;

    private String secretKey;

    private String bucket;
}
