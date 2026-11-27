package com.asset.dao.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * document_version 表映射。版本是不可变资产，只增不改，故无 updateTime / deleted。
 *
 * <p>字段与建表 SQL 一一对应，不携带任何业务派生值（如 deduplicated / reason）——
 * 那些是判重流程的产物，属于 BO / VO 层。
 */
@Data
public class DocumentVersionEntity {

    private Long id;

    private Long documentId;

    /** 内容的第几次演进，从 1 起。不掺入无实质变化的上传尝试 */
    private Integer versionNo;

    /** 原始文件字节 SHA-256，64 位小写十六进制 */
    private String rawSha256;

    /** 规范化文本 SHA-256，64 位小写十六进制 */
    private String normalizedTextSha256;

    /** 规范化规则版本，当前恒为 1 */
    private Integer normalizerVersion;

    /** 原件对象键 project_id/document_id/version_no */
    private String tosKey;

    /** 仅用于展示，不参与对象键 */
    private String originalFilename;

    /** md / txt / docx */
    private String fileType;

    private Long fileSize;

    private String source;

    private Long createBy;

    private LocalDateTime createTime;
}