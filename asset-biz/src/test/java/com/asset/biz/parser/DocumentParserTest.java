package com.asset.biz.parser;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 解析产物必须保留原始结构；规范化只发生在哈希支路，解析器不做任何裁剪。
 */
class DocumentParserTest {

    private final MdParser mdParser = new MdParser();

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
        assertEquals("需求正文", mdParser.parse("需求正文".getBytes(Charset.forName("GB18030"))));
    }
}
