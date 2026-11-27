package com.asset.biz.hash;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 哈希输出是与数据库的硬契约：CHAR(64)、十六进制、小写。
 */
class HashCalculatorTest {

    @Test
    @DisplayName("已知向量：SHA-256(\"abc\") 标准值")
    void shouldMatchKnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                HashCalculator.sha256OfBytes("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("输出恒为 64 位小写十六进制")
    void shouldProduceLowercaseHex() {
        String hash = HashCalculator.sha256OfText("需求文档 ABC");
        assertTrue(hash.matches("[0-9a-f]{64}"), "实际输出: " + hash);
    }

    @Test
    @DisplayName("文本哈希固定 UTF-8：与显式 UTF-8 字节哈希一致")
    void textHashShouldEqualUtf8BytesHash() {
        String text = "密码至少 8 位";
        assertEquals(HashCalculator.sha256OfBytes(text.getBytes(StandardCharsets.UTF_8)),
                HashCalculator.sha256OfText(text));
    }

    @Test
    @DisplayName("内容不同则哈希不同；空输入也有确定值")
    void differentContentDifferentHash() {
        assertNotEquals(HashCalculator.sha256OfText("甲"), HashCalculator.sha256OfText("乙"));
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                HashCalculator.sha256OfBytes(new byte[0]));
    }
}
