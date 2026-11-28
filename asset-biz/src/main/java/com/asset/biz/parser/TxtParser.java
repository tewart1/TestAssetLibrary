package com.asset.biz.parser;

import com.asset.biz.validator.EncodingDetector;
import org.springframework.stereotype.Component;

/**
 * TXT 与 MD 当前行为一致，仍独立成策略：两者的"解析"语义将来可能分化。
 */
// Bean 名即策略键，同 MdParser
@Component("txt")
public class TxtParser implements DocumentParser {

    /** 策略注册键：txt */
    @Override
    public String fileType() {
        return "txt";
    }

    /** 仅解码（UTF-8 / GB18030，去 BOM），文本原样保留 */
    @Override
    public String parse(byte[] bytes) {
        return EncodingDetector.decode(bytes);
    }
}
