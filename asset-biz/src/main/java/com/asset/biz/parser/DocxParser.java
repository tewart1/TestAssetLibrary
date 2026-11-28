package com.asset.biz.parser;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;

/**
 * DOCX 用 POI 提取正文文本。zip 签名已在 FileValidator 校验，
 * 此处失败即"是 zip 但不是合法 DOCX"或文件损坏。
 */
// Bean 名即策略键，同 MdParser
@Component("docx")
public class DocxParser implements DocumentParser {

    /** 策略注册键：docx */
    @Override
    public String fileType() {
        return "docx";
    }

    /** POI 提取正文文本；zip 签名已前置校验，此处失败即文件损坏或伪造 DOCX */
    @Override
    public String parse(byte[] bytes) {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes));
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            return extractor.getText();
        } catch (Exception e) {
            throw new BizException(ErrorCodes.PARSE_FAILED, "DOCX 解析失败：" + e.getMessage());
        }
    }
}
