package com.asset.biz.config;

import com.volcengine.tos.TOSV2;
import com.volcengine.tos.TOSV2ClientBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
/**
 * `@Configuration` — 告诉 Spring："这个类是配置源，里面有`@Bean` 方法，启动时请调用它们并把返回值放进容器。"
 * `@EnableConfigurationProperties(TosProperties.class)` — 把`TosProperties` 注册成 Bean 并触发绑定。上一条消息说过：`@ConfigurationProperties` 只声明"怎么绑"，这行才是"启用它"。
 */
@Configuration
@EnableConfigurationProperties(TosProperties.class)
public class TosConfig {

    /**
     * TOSV2 客户端线程安全，全局单例复用连接池。
     * 参数顺序为 (region, endpoint, ak, sk)，由 javap -c 反编译 build 方法体确认：
     * 第 1 参数传入 .region()，第 2 参数传入 .endpoint()。
     */
    @Bean(destroyMethod = "close")
    public TOSV2 tosClient(TosProperties properties) {
        return new TOSV2ClientBuilder().build(
                properties.getRegion(),
                properties.getEndpoint(),
                properties.getAccessKey(),
                properties.getSecretKey());
    }
}
