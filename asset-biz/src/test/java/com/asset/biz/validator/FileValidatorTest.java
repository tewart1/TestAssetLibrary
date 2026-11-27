package com.asset.biz.validator;

import com.asset.biz.common.BizException;
import com.asset.biz.config.UploadProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 覆盖体积上限、后缀白名单、magic number、编码判定四类失败分支与正常路径。
 */
class FileValidatorTest {

    private UploadProperties properties;
    private FileValidator validator;

    @BeforeEach
    void setUp() {
        properties = new UploadProperties();
        validator = new FileValidator(properties);
    }

    private byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private String codeOf(Runnable action) {
        BizException e = assertThrows(BizException.class, action::run);
        return e.getCode();
    }

    @Test
    @DisplayName("正常 md / txt / 大写后缀均通过，返回小写类型")
    void shouldAcceptWhitelistedTypes() {
        assertEquals("md", validator.validate("需求.md", utf8("# 标题")));
        assertEquals("txt", validator.validate("需求.txt", utf8("正文")));
        assertEquals("md", validator.validate("README.MD", utf8("# t")));
    }

    @Test
    @DisplayName("后缀不在白名单 / 无后缀 → FILE_TYPE_UNSUPPORTED")
    void shouldRejectUnsupportedExtension() {
        assertEquals("FILE_TYPE_UNSUPPORTED", codeOf(() -> validator.validate("需求.pdf", utf8("x"))));
        assertEquals("FILE_TYPE_UNSUPPORTED", codeOf(() -> validator.validate("README", utf8("x"))));
        assertEquals("FILE_TYPE_UNSUPPORTED", codeOf(() -> validator.validate(null, utf8("x"))));
    }

    @Test
    @DisplayName("空文件 → FILE_EMPTY")
    void shouldRejectEmptyFile() {
        assertEquals("FILE_EMPTY", codeOf(() -> validator.validate("a.md", new byte[0])));
        assertEquals("FILE_EMPTY", codeOf(() -> validator.validate("a.md", null)));
    }

    @Test
    @DisplayName("md/txt 与 docx 上限分开生效")
    void shouldEnforcePerTypeSizeLimit() {
        properties.setMaxSizeMdTxt(10);
        properties.setMaxSizeDocx(20);
        byte[] eleven = "12345678901".getBytes(StandardCharsets.UTF_8);
        assertEquals("FILE_TOO_LARGE", codeOf(() -> validator.validate("a.md", eleven)));
        // 同样 11 字节，docx 上限 20 且带合法 zip 头 → 通过
        byte[] docxBytes = new byte[11];
        System.arraycopy(new byte[]{0x50, 0x4B, 0x03, 0x04}, 0, docxBytes, 0, 4);
        assertEquals("docx", validator.validate("a.docx", docxBytes));
    }

    @Test
    @DisplayName("docx 后缀但非 zip 内容 → FILE_CONTENT_MISMATCH")
    void shouldRejectFakeDocx() {
        assertEquals("FILE_CONTENT_MISMATCH",
                codeOf(() -> validator.validate("伪造.docx", utf8("我只是纯文本"))));
    }

    @Test
    @DisplayName("UTF-8 / UTF-8 BOM / GB18030 均通过编码判定")
    void shouldAcceptSupportedEncodings() {
        assertEquals("md", validator.validate("a.md", utf8("需求文档")));
        byte[] withBom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = utf8("需求文档");
        byte[] bomBytes = new byte[withBom.length + body.length];
        System.arraycopy(withBom, 0, bomBytes, 0, withBom.length);
        System.arraycopy(body, 0, bomBytes, withBom.length, body.length);
        assertEquals("md", validator.validate("a.md", bomBytes));
        assertEquals("txt", validator.validate("a.txt", "需求文档".getBytes(Charset.forName("GB18030"))));
    }

    @Test
    @DisplayName("UTF-8 与 GB18030 均非法的字节 → ENCODING_INVALID")
    void shouldRejectInvalidEncoding() {
        // 0x80 在 UTF-8 中是孤立续字节，在 GB18030 中不是合法首字节
        assertEquals("ENCODING_INVALID",
                codeOf(() -> validator.validate("a.md", new byte[]{(byte) 0x80, (byte) 0x80})));
    }
}
