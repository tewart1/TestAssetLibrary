package com.asset.biz.validator;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.config.UploadProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * 上传文件校验：体积上限、后缀白名单、编码判定。当前仅支持 md；
 * md 为纯文本无 magic number，后缀决定“声明的格式”，编码判定决定“真实的格式”。
 */
@Component
@RequiredArgsConstructor
public class FileValidator {

    // 允许文件格式
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("md");

    private final UploadProperties properties;

    /** 校验通过返回小写文件类型（md），失败抛 BizException */
    public String validate(String filename, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new BizException(ErrorCodes.FILE_EMPTY, "文件内容为空");
        }
        // 获取小写文件后缀并校验白名单
        String fileType = extensionOf(filename);
        // 校验文件大小是否超过最大限制
        long maxSize = properties.getMaxSizeMd();
        if (bytes.length > maxSize) {
            throw new BizException(ErrorCodes.FILE_TOO_LARGE,
                    String.format("%s 文件超过大小上限 %dMB", fileType, maxSize / 1024 / 1024));
        }
        // md 无 magic number，真实格式校验即编码判定
        EncodingDetector.detect(bytes);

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
            throw new BizException(ErrorCodes.FILE_TYPE_UNSUPPORTED, "仅支持 md 文件");
        }
        return ext;
    }
}
