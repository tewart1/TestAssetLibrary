-- 1.5 正式发布：存量库迁移脚本（人工一次性执行）
-- 作用：为已按旧版 schema.sql 建库的环境补建 1.5 两张新表（新库直接执行 schema.sql 即可）
-- 语义与 schema.sql 中同名 DDL 完全一致；可重复执行（IF NOT EXISTS）
-- 本脚本不修改任何已有表；test_case_draft / test_case_review_record 无结构变更

USE `test_asset_library`;

CREATE TABLE IF NOT EXISTS `test_case_release`
(
    `id`                  BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_version_id` BIGINT      NOT NULL COMMENT '所属文档版本 id',
    `release_no`          INT         NOT NULL COMMENT '版本内发布序号，从 1 起；最大者即当前生效批次',
    `review_record_id`    BIGINT      NOT NULL COMMENT '授权本次发布的审核记录 id（必须 APPROVED）',
    `draft_fingerprint`   CHAR(64)    NOT NULL COMMENT '发布时草稿集 SHA-256 指纹，须与审核记录一致',
    `case_count`          INT         NOT NULL COMMENT '本批次正式用例数（不含被驳回草稿）',
    `create_by`           BIGINT      NOT NULL COMMENT '发布人 id',
    `create_time`         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发布时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_release_review_record` (`review_record_id`),
    UNIQUE KEY `uk_release_version_no` (`document_version_id`, `release_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='测试用例正式发布批次';

CREATE TABLE IF NOT EXISTS `test_case_snapshot`
(
    `id`                   BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `release_id`           BIGINT       NOT NULL COMMENT '归属发布批次 id',
    `document_version_id`  BIGINT       NOT NULL COMMENT '所属文档版本 id（冗余，便于按版本直查）',
    `seq`                  INT          NOT NULL COMMENT '沿用草稿版本内序号，展示为 C{seq}；驳回跳号属正常',
    `title`                VARCHAR(512) NOT NULL COMMENT '用例标题',
    `preconditions`        JSON         NOT NULL COMMENT '前置条件，JSON 字符串数组',
    `steps`                JSON         NOT NULL COMMENT '步骤，JSON 字符串数组',
    `expected_result`      TEXT         NOT NULL COMMENT '预期结果',
    `priority`             VARCHAR(16)  NOT NULL COMMENT 'P0 / P1 / P2 / P3',
    `case_type`            VARCHAR(32)  NOT NULL COMMENT '正常 / 异常 / 边界 / 回归',
    `risk_points`          JSON         NOT NULL COMMENT '风险点，JSON 字符串数组',
    `requirement_item_id`  BIGINT       NOT NULL COMMENT '关联需求条目 id（结构化追溯）',
    `requirement_seq`      INT          NOT NULL COMMENT '关联需求 version 内 seq 快照',
    `requirement_title`    VARCHAR(512) NOT NULL COMMENT '关联需求标题快照',
    `requirement_quote`    TEXT         NOT NULL COMMENT '关联需求原文引文快照',
    `requirement_block_id` VARCHAR(16)  NOT NULL COMMENT '关联需求来源块 id',
    `create_time`          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '快照生成时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_snapshot_release_seq` (`release_id`, `seq`),
    KEY `idx_snapshot_version` (`document_version_id`, `release_id`),
    KEY `idx_snapshot_requirement` (`requirement_item_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='正式测试用例快照（不可变资产）';