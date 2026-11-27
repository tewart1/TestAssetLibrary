package com.asset.biz.validator;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * 文本编码判定：UTF-8（含 BOM）优先，GB18030 兜底，两者皆非法则拒绝。
 * 严格解码（REPORT），不做"尽力而为"的替换解码——替换会静默改变内容哈希。
 */
public final class EncodingDetector {

    private static final Charset GB18030 = Charset.forName("GB18030");
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    /** 工具类，禁实例化 */
    private EncodingDetector() {
    }

    /**
     * 判定字节流编码：UTF-8（含 BOM）优先，GB18030 兜底。
     * 两者皆非法抛 BizException(ENCODING_INVALID)，不做替换解码。
     */
    public static Charset detect(byte[] bytes) {
        if (hasUtf8Bom(bytes) || decodable(StandardCharsets.UTF_8, bytes)) {
            return StandardCharsets.UTF_8;
        }
        if (decodable(GB18030, bytes)) {
            return GB18030;
        }
        throw new BizException(ErrorCodes.ENCODING_INVALID, "无法识别的文本编码，仅支持 UTF-8 / GB18030");
    }

    /** 按判定结果解码并去除 UTF-8 BOM（BOM 属编辑器产物，不应进入解析文本） */
    public static String decode(byte[] bytes) {
        String text = new String(bytes, detect(bytes));
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private static boolean hasUtf8Bom(byte[] bytes) {
        // 是否以 EF BB BF 开头
        if (bytes.length < UTF8_BOM.length) {
            return false;
        }
        for (int i = 0; i < UTF8_BOM.length; i++) {
            if (bytes[i] != UTF8_BOM[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean decodable(Charset charset, byte[] bytes) {
        // 严格解码探测：任一非法字节即 REPORT 报错，返回 false
        try {
            charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }
}
