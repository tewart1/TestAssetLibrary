package com.asset.biz.parser;

import com.asset.biz.validator.EncodingDetector;
import org.springframework.stereotype.Component;

/**
 * Markdown 即纯文本：只做编码解码，不识别 / 裁剪任何 Markdown 结构。
 */
@Component
public class MdParser implements DocumentParser {

    /** 策略注册键：md */
    @Override
    public String fileType() {
        return "md";
    }

    /** 仅解码（UTF-8 / GB18030，去 BOM），Markdown 结构原样保留 */
    @Override
    public String parse(byte[] bytes) {
        return EncodingDetector.decode(bytes);
    }
}
