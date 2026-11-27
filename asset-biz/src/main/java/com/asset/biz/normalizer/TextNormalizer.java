package com.asset.biz.normalizer;

import java.text.Normalizer;

/**
 * 文本规范化，产出仅用于计算 normalized_text_sha256。
 *
 * <p>规则见 PRD 1.1.5：极简版，只消除载体噪声，不做格式降级。
 * 五条规则按固定顺序执行，顺序本身是规格的一部分——NFKC 可能产生新的空白或兼容字符，
 * 调换顺序会改变结果哈希。
 *
 * <p>本类不识别 Markdown 结构，因此不得引入"裁剪行尾空白""折叠连续空行"等处理：
 * 前者会破坏 Markdown 硬换行（行尾两空格），后者会改写代码块内容。
 *
 * <p>无状态、线程安全。
 */
public final class TextNormalizer {

    /** 规则版本。恒为 1，作为保险丝落库；规则一旦演进须走全库重算迁移，不允许新旧共存。 */
    public static final int NORMALIZER_VERSION = 1;

    private TextNormalizer() {
    }

    public static String normalize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String result = text;
        // 1. 去除 BOM（U+FEFF 亦属零宽字符，此处先行处理以便语义清晰）
        result = result.replace("\uFEFF", "");
        // 2. 统一换行：\r\n 与孤立 \r 均转为 \n
        result = result.replace("\r\n", "\n").replace('\r', '\n');
        // 3. Unicode NFKC 归一化
        result = Normalizer.normalize(result, Normalizer.Form.NFKC);
        // 4. 去除零宽字符 U+200B–U+200D 及 NFKC 后可能残留的 U+FEFF
        result = result.replaceAll("[\u200B-\u200D\uFEFF]", "");
        // 5. 首尾 trim
        return result.strip();
    }
}
