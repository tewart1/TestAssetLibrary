package com.asset.biz.config;

import com.volcengine.tos.TOSV2;
import com.volcengine.tos.TOSV2ClientBuilder;
import com.volcengine.tos.TosServerException;
import com.volcengine.tos.model.bucket.HeadBucketV2Input;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * TOS 连通性验证。不加载 Spring 上下文，避免数据库未就绪的干扰。
 *
 * 仅在环境变量齐备时执行；headBucket 为只读操作，不创建对象、不产生存储费用。
 * 运行前需 source .env 导出 TOS_* 变量。
 */
class TosConnectivityTest {

    @Test
    @EnabledIfEnvironmentVariable(named = "TOS_ACCESS_KEY", matches = ".+")
    void headBucketShouldSucceed() throws java.io.IOException {
        String endpoint = System.getenv("TOS_ENDPOINT");
        String region = System.getenv("TOS_REGION");
        String bucket = System.getenv("TOS_BUCKET");

        // 参数顺序 (region, endpoint, ak, sk)，经 javap -c 核实方法体确认
        try (TOSV2 client = new TOSV2ClientBuilder().build(
                region, endpoint,
                System.getenv("TOS_ACCESS_KEY"),
                System.getenv("TOS_SECRET_KEY"))) {

            var output = client.headBucket(new HeadBucketV2Input().setBucket(bucket));
            assertNotNull(output);
            System.out.printf("TOS 连通正常: bucket=%s, region=%s%n", bucket, region);

        } catch (TosServerException e) {
            throw new AssertionError(String.format(
                    "TOS 返回错误: status=%d, code=%s, ec=%s, message=%s",
                    e.getStatusCode(), e.getCode(), e.getEc(), e.getMessage()), e);
        }
    }
}
