-- 1.4 待审核与人工确认：存量库迁移脚本
-- 作用：为已按旧版 schema.sql 建库的环境补建 1.4 两张新表（新库直接执行 schema.sql 即可）
-- 语义与 schema.sql 中同名 DDL 完全一致；可重复执行（IF NOT EXISTS）
-- 本脚本不修改任何已有表；test_case_draft 无结构变更（单条编辑复用既有 update_by/update_time）

USE `test_asset_library`;

CREATE TABLE IF NOT EXISTS `test_case_review_report`
(
    `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_version_id` BIGINT        NOT NULL COMMENT '所属文档版本 id',
    `status`              VARCHAR(16)   NOT NULL COMMENT 'SUCCESS / FAILED',
    `draft_fingerprint`   CHAR(64)      NOT NULL COMMENT '评审时草稿集 SHA-256 指纹，十六进制小写',
    `overall`             VARCHAR(32)            DEFAULT NULL COMMENT 'PASS / PASS_WITH_CONCERNS / NEEDS_REWORK',
    `report_json`         JSON                   DEFAULT NULL COMMENT '完整评审报告：覆盖 / 问题 / 风险 / 未检查项',
    `model`               VARCHAR(128)           DEFAULT NULL COMMENT '模型名，失败时可能为空',
    `prompt_version`      INT                    DEFAULT NULL COMMENT '评审提示词版本',
    `tool_step_count`     INT                    DEFAULT NULL COMMENT 'Agent 工具调用步数，观测用',
    `finding_count`       INT                    DEFAULT NULL COMMENT '问题项数量',
    `high_finding_count`  INT                    DEFAULT NULL COMMENT 'HIGH 级问题项数量',
    `error_message`       VARCHAR(1024)          DEFAULT NULL COMMENT '失败原因',
    `duration_ms`         BIGINT        NOT NULL COMMENT '执行耗时毫秒',
    `create_by`           BIGINT        NOT NULL COMMENT '评审发起人 id',
    `create_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '执行时间',
    PRIMARY KEY (`id`),
    KEY `idx_review_report_version` (`document_version_id`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='测试用例评审报告执行记录';

CREATE TABLE IF NOT EXISTS `test_case_review_record`
(
    `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_version_id` BIGINT        NOT NULL COMMENT '所属文档版本 id',
    `draft_fingerprint`   CHAR(64)      NOT NULL COMMENT '审核对应的草稿集 SHA-256 指纹',
    `decision`            VARCHAR(16)   NOT NULL COMMENT 'APPROVED / REJECTED',
    `comment`             VARCHAR(1024)          DEFAULT NULL COMMENT '整体审核意见',
    `case_decisions`      JSON          NOT NULL COMMENT '逐条决定 [{case_seq,action,comment}]，action=ACCEPT/EDITED/REJECTED',
    `create_by`           BIGINT        NOT NULL COMMENT '审核人 id',
    `create_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
    PRIMARY KEY (`id`),
    KEY `idx_review_record_version` (`document_version_id`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='测试用例人工审核记录';
