package com.asset.biz.validator;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.config.UploadProperties;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * 上传文件校验：体积上限（按格式细分）、后缀白名单、真实格式（magic number）/ 编码。
 * 后缀决定"声明的格式"，magic / 编码决定"真实的格式"，两者不符即拒绝。
 */
@Component
public class FileValidator {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("md", "txt", "docx");
    private static final byte[] ZIP_MAGIC = {0x50, 0x4B, 0x03, 0x04};

    private final UploadProperties properties;

    /** 注入按格式细分的体积阈值配置 */
    public FileValidator(UploadProperties properties) {
        this.properties = properties;
    }

    /** 校验通过返回小写文件类型（md / txt / docx），失败抛 BizException */
    public String validate(String filename, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new BizException(ErrorCodes.FILE_EMPTY, "文件内容为空");
        }
        String fileType = extensionOf(filename);
        long maxSize = "docx".equals(fileType) ? properties.getMaxSizeDocx() : properties.getMaxSizeMdTxt();
        if (bytes.length > maxSize) {
            throw new BizException(ErrorCodes.FILE_TOO_LARGE,
                    String.format("%s 文件超过大小上限 %dMB", fileType, maxSize / 1024 / 1024));
        }
        if ("docx".equals(fileType)) {
            if (!startsWith(bytes, ZIP_MAGIC)) {
                throw new BizException(ErrorCodes.FILE_CONTENT_MISMATCH, "文件后缀为 docx，但内容不是有效的 DOCX（zip）格式");
            }
        } else {
            // md / txt 无 magic number，真实格式校验即编码判定
            EncodingDetector.detect(bytes);
        }
        return fileType;
    }

    private String extensionOf(String filename) {
        // 取小写后缀并查白名单；无后缀 / 不在白名单即拒绝
        if (filename == null) {
            throw new BizException(ErrorCodes.FILE_TYPE_UNSUPPORTED, "缺少文件名");
        }
        int dot = filename.lastIndexOf('.');
        String ext = dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BizException(ErrorCodes.FILE_TYPE_UNSUPPORTED, "仅支持 md / txt / docx 文件");
        }
        return ext;
    }

    private boolean startsWith(byte[] bytes, byte[] prefix) {
        // 字节是否以指定 magic 前缀开头
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
