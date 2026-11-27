package com.asset.biz.tos;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.config.TosProperties;
import com.volcengine.tos.TOSV2;
import com.volcengine.tos.model.object.GetObjectV2Input;
import com.volcengine.tos.model.object.PutObjectInput;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * TOS 读写封装。对象键由调用方构造（project_id/document_id/version_no），
 * 本类只负责传输与异常转译，不掺业务语义。
 */
@Component
public class TosUtil {

    private final TOSV2 client;
    private final TosProperties properties;

    /** 注入全局单例客户端（线程安全，复用连接池）与 bucket 配置 */
    public TosUtil(TOSV2 client, TosProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    /** 上传原始字节到配置 bucket 的指定 key；任何异常转译为 TOS_UPLOAD_FAILED */
    public void putBytes(String key, byte[] bytes) {
        try {
            // 类名经 javap 核实：2.9.19 的上传入参是 PutObjectInput（无 V2 后缀），下载才是 GetObjectV2Input
            client.putObject(new PutObjectInput()
                    .setBucket(properties.getBucket())
                    .setKey(key)
                    .setContentLength(bytes.length)
                    .setContent(new ByteArrayInputStream(bytes)));
        } catch (Exception e) {
            throw new BizException(ErrorCodes.TOS_UPLOAD_FAILED, "原件上传对象存储失败：" + e.getMessage());
        }
    }

    /** 按 key 读取对象内容。供后续下载 / 校验使用，1.1 主流程未调用 */
    public byte[] getBytes(String key) {
        try (var output = client.getObject(new GetObjectV2Input()
                .setBucket(properties.getBucket())
                .setKey(key))) {
            return output.getContent().readAllBytes();
        } catch (IOException | RuntimeException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "读取对象存储失败：" + e.getMessage());
        }
    }
}
