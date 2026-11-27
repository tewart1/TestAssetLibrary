package com.asset.biz.hash;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * SHA-256 计算，产出 raw_sha256 与 normalized_text_sha256。
 *
 * <p>输出格式是与数据库的硬契约：CHAR(64)、十六进制、<b>小写</b>。
 * 大小写不统一会使 uk_doc_raw / uk_doc_norm 判重失效——同一内容产生两个不同键，
 * 静默生成重复版本。故此处集中收口，禁止业务代码自行拼装哈希字符串。
 *
 * <p>无状态、线程安全：每次调用新建 MessageDigest，不共享实例
 * （MessageDigest 本身有内部状态，复用会导致并发下结果错乱）。
 */
public final class HashCalculator {

    private HashCalculator() {
    }

    /**
     * 原始文件字节哈希。必须在解码为字符串<b>之前</b>计算，
     * 否则无法识别"字节完全相同"的文件，IDENTICAL_FILE 判定会失效。
     */
    public static String sha256OfBytes(byte[] bytes) {
        return HexFormat.of().formatHex(digest().digest(bytes));
    }

    /**
     * 规范化文本哈希。入参应为 TextNormalizer.normalize 的产物。
     * 固定 UTF-8 编码：平台默认编码随环境变化，会让同一文本在不同机器上算出不同哈希。
     */
    public static String sha256OfText(String text) {
        return sha256OfBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 JDK 规范强制要求支持的算法，此分支不可能触发
            throw new IllegalStateException("JVM 不支持 SHA-256", e);
        }
    }
}
