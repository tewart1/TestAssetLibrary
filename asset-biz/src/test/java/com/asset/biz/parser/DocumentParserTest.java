package com.asset.biz.parser;

import com.asset.biz.common.BizException;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 解析产物必须保留原始结构；规范化只发生在哈希支路，解析器不做任何裁剪。
 */
class DocumentParserTest {

    private final MdParser mdParser = new MdParser();
    private final TxtParser txtParser = new TxtParser();
    private final DocxParser docxParser = new DocxParser();

    @Test
    @DisplayName("md 解析原样保留 Markdown 结构（标题 / 列表 / 空行 / 行尾空格）")
    void mdShouldPreserveStructure() {
        String text = "# 标题\n\n- 项1  \n- 项2\n\n```sql\nSELECT 1\n```";
        assertEquals(text, mdParser.parse(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("UTF-8 BOM 被去除，GB18030 正确解码")
    void shouldHandleBomAndGb18030() {
        assertEquals("需求正文", mdParser.parse("\uFEFF需求正文".getBytes(StandardCharsets.UTF_8)));
        assertEquals("需求正文", txtParser.parse("需求正文".getBytes(Charset.forName("GB18030"))));
    }

    @Test
    @DisplayName("docx 提取正文文本（测试内用 POI 生成真实 DOCX）")
    void docxShouldExtractText() throws Exception {
        byte[] docxBytes;
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            document.createParagraph().createRun().setText("登录需求正文");
            document.write(out);
            docxBytes = out.toByteArray();
        }
        assertTrue(docxParser.parse(docxBytes).contains("登录需求正文"));
    }

    @Test
    @DisplayName("zip 头合法但内容损坏 → PARSE_FAILED")
    void corruptDocxShouldFail() {
        byte[] fake = {0x50, 0x4B, 0x03, 0x04, 1, 2, 3, 4};
        BizException e = assertThrows(BizException.class, () -> docxParser.parse(fake));
        assertEquals("PARSE_FAILED", e.getCode());
    }
}
