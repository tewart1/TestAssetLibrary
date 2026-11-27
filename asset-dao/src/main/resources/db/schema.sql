-- TestAssetLibrary 1.1 建表脚本
-- 目标库：test_asset_library（与 application.yml 的 DB_NAME 默认值一致）
-- 约定：InnoDB + utf8mb4，下划线命名，uk_/idx_ 前缀，不建外键约束
-- 可重复执行：全部使用 IF NOT EXISTS，不会覆盖已有数据

CREATE DATABASE IF NOT EXISTS `test_asset_library`
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_general_ci;

USE `test_asset_library`;

-- ---------------------------------------------------------------------
-- project：工作空间，同时是资产隔离边界
-- 同名唯一性由应用层查重保证，deleted 不纳入唯一键（0/1 仅两值，会导致二次删除冲突）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `project`
(
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`        VARCHAR(128) NOT NULL COMMENT '项目名',
    `description` VARCHAR(512)          DEFAULT NULL COMMENT '描述',
    `owner_id`    BIGINT       NOT NULL COMMENT '归属人 id，仅表达归属事实，不做权限校验',
    `create_by`   BIGINT       NOT NULL COMMENT '创建人 id',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_by`   BIGINT                DEFAULT NULL COMMENT '更新人 id',
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '0 正常 / 1 删除',
    PRIMARY KEY (`id`),
    KEY `idx_owner_deleted` (`owner_id`, `deleted`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='项目 / 工作空间';

-- ---------------------------------------------------------------------
-- document：逻辑文档，如《登录模块 PRD》
-- 去重范围限定在同一 document 内，跨文档内容相同仅提示不拦截
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `document`
(
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `project_id`  BIGINT       NOT NULL COMMENT '归属项目 id',
    `name`        VARCHAR(255) NOT NULL COMMENT '逻辑文档名',
    `create_by`   BIGINT       NOT NULL COMMENT '创建人 id',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_by`   BIGINT                DEFAULT NULL COMMENT '更新人 id',
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '0 正常 / 1 删除',
    PRIMARY KEY (`id`),
    KEY `idx_project_deleted` (`project_id`, `deleted`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='逻辑文档';

-- ---------------------------------------------------------------------
-- document_version：文档版本，不可变资产，只增不改
-- 无 status：判重命中与处理失败均不落库，每条记录必然是有效新版本
-- 无 deleted / update_time：版本不可变，将来若需软删再补
-- 三个唯一索引是数据正确性的最终防线，也是 version_no 并发争用的兜底
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `document_version`
(
    `id`                     BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_id`            BIGINT       NOT NULL COMMENT '所属逻辑文档 id',
    `version_no`             INT          NOT NULL COMMENT '内容的第几次演进，从 1 起',
    `raw_sha256`             CHAR(64)     NOT NULL COMMENT '原始文件字节 SHA-256，十六进制小写',
    `normalized_text_sha256` CHAR(64)     NOT NULL COMMENT '规范化文本 SHA-256，十六进制小写',
    `normalizer_version`     INT          NOT NULL DEFAULT 1 COMMENT '规范化规则版本，当前恒为 1',
    `tos_key`                VARCHAR(512) NOT NULL COMMENT '原件对象键 project_id/document_id/version_no',
    `original_filename`      VARCHAR(255) NOT NULL COMMENT '原始文件名，仅用于展示，不参与对象键',
    `file_type`              VARCHAR(16)  NOT NULL COMMENT 'md / txt / docx',
    `file_size`              BIGINT       NOT NULL COMMENT '字节数',
    `source`                 VARCHAR(64)           DEFAULT NULL COMMENT '来源',
    `create_by`              BIGINT       NOT NULL COMMENT '上传人 id',
    `create_time`            DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_doc_raw` (`document_id`, `raw_sha256`),
    UNIQUE KEY `uk_doc_norm` (`document_id`, `normalized_text_sha256`),
    UNIQUE KEY `uk_doc_version` (`document_id`, `version_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='文档版本';