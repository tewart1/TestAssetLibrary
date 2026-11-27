package com.asset.biz.normalizer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * 覆盖 PRD 1.1.5 的五条规则、明确不做的处理，以及 NFKC 的已知副作用。
 */
class TextNormalizerTest {

    // ---------- 五条规则 ----------

    @Test
    @DisplayName("规则1：去除 BOM")
    void shouldStripBom() {
        assertEquals("需求正文", TextNormalizer.normalize("\uFEFF需求正文"));
    }

    @Test
    @DisplayName("规则2：CRLF 与孤立 CR 统一为 LF")
    void shouldUnifyLineEndings() {
        String expected = "第一行\n第二行\n第三行";
        assertEquals(expected, TextNormalizer.normalize("第一行\r\n第二行\r第三行"));
    }

    @Test
    @DisplayName("规则3：NFKC 归一化兼容字符")
    void shouldApplyNfkc() {
        // 全角字母数字属兼容字符，NFKC 会转为半角
        assertEquals("ABC123", TextNormalizer.normalize("ＡＢＣ１２３"));
        // 连字 ﬁ 分解为 fi
        assertEquals("file", TextNormalizer.normalize("ﬁle"));
    }

    @Test
    @DisplayName("规则4：去除零宽字符")
    void shouldRemoveZeroWidthChars() {
        assertEquals("登录规则", TextNormalizer.normalize("登\u200B录\u200C规\u200D则"));
    }

    @Test
    @DisplayName("规则5：首尾空白裁剪")
    void shouldStripLeadingAndTrailingWhitespace() {
        assertEquals("正文", TextNormalizer.normalize("\n\t  正文  \n\n"));
    }

    // ---------- 明确不做：这些差异必须被判为「内容已变更」 ----------

    @Test
    @DisplayName("保留 Markdown 强调标记：加粗与否是真实差异")
    void shouldKeepMarkdownEmphasis() {
        assertNotEquals(
                TextNormalizer.normalize("密码**必填**"),
                TextNormalizer.normalize("密码必填"));
    }

    @Test
    @DisplayName("保留行尾空格：Markdown 硬换行是语义")
    void shouldKeepTrailingSpacesInsideText() {
        assertNotEquals(
                TextNormalizer.normalize("第一行  \n第二行"),
                TextNormalizer.normalize("第一行\n第二行"));
    }

    @Test
    @DisplayName("保留连续空行：不折叠")
    void shouldKeepConsecutiveBlankLines() {
        assertNotEquals(
                TextNormalizer.normalize("甲\n\n\n乙"),
                TextNormalizer.normalize("甲\n乙"));
    }

    @Test
    @DisplayName("代码块内容原样保留")
    void shouldKeepCodeBlockIntact() {
        String code = "```sql\nSELECT  *\n  FROM t\n\n WHERE a=1\n```";
        assertEquals(code, TextNormalizer.normalize(code));
    }

    @Test
    @DisplayName("列表顺序是语义：调序判为变更")
    void shouldTreatListReorderAsChange() {
        assertNotEquals(
                TextNormalizer.normalize("1. 校验\n2. 落库"),
                TextNormalizer.normalize("1. 落库\n2. 校验"));
    }

    @Test
    @DisplayName("NFKC 副作用：兼容类标点被转换，非兼容类保留（PRD 1.1.5 已接受）")
    void nfkcConvertsCompatibilityPunctuationOnly() {
        // U+FF00–FFEF 半角及全角形式：全部转换
        assertEquals("用户名,密码。", TextNormalizer.normalize("用户名，密码。"));
        assertEquals("甲、乙:丙;丁!戊?", TextNormalizer.normalize("甲、乙：丙；丁！戊？"));
        // U+3000–303F CJK 符号和标点：非兼容字符，保留
        assertEquals("。、《》「」", TextNormalizer.normalize("。、《》「」"));
    }

    @Test
    @DisplayName("表格管道符与对齐行原样保留")
    void shouldKeepTableSyntax() {
        String table = "| 字段 | 类型 |\n| --- | --- |\n| id | BIGINT |";
        assertEquals(table, TextNormalizer.normalize(table));
    }

    // ---------- 边界 ----------

    @Test
    @DisplayName("null 与空串返回空串，不抛异常")
    void shouldHandleNullAndEmpty() {
        assertEquals("", TextNormalizer.normalize(null));
        assertEquals("", TextNormalizer.normalize(""));
        assertEquals("", TextNormalizer.normalize("   \n\t "));
    }

    @Test
    @DisplayName("幂等：规范化两次结果相同")
    void shouldBeIdempotent() {
        String raw = "\uFEFFＡＢＣ\r\n正文\u200B  \n\n";
        String once = TextNormalizer.normalize(raw);
        assertEquals(once, TextNormalizer.normalize(once));
    }

    // ---------- 业务场景：载体噪声应被消除 ----------

    @Test
    @DisplayName("同一内容的 Windows / Mac 导出版本哈希输入一致")
    void shouldEqualAcrossPlatformExports() {
        String windows = "\uFEFF# 登录模块\r\n\r\n密码必填\r\n";
        String mac = "# 登录模块\n\n密码必填\n";
        assertEquals(TextNormalizer.normalize(windows), TextNormalizer.normalize(mac));
    }

    // ---------- NFKC 已知副作用（记录事实，非缺陷断言） ----------

    @Test
    @DisplayName("NFKC 副作用：带圈数字与罗马数字会被分解")
    void nfkcSideEffectOnSpecialSymbols() {
        assertEquals("1", TextNormalizer.normalize("①"));
        assertEquals("I", TextNormalizer.normalize("Ⅰ"));
        assertEquals("No", TextNormalizer.normalize("№"));
    }
}
