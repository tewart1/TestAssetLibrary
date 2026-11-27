package com.asset.biz.parser;

/**
 * 策略接口：把上传原件解析为纯文本。三种格式差异真实存在且会扩展（如 PDF）。
 * 解析产物保留原始结构（标题 / 列表 / 换行），规范化只发生在哈希支路。
 */
public interface DocumentParser {

    /** 本策略处理的小写文件类型 */
    String fileType();

    /** 解析失败抛 BizException(PARSE_FAILED) */
    String parse(byte[] bytes);
}
