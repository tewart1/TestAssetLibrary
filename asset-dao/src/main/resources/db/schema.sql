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

-- ---------------------------------------------------------------------
-- requirement_item：1.2 结构化需求条目
-- 定位字段（block_id / heading_path / line_start / line_end / source_quote）由代码生成，
-- 行号在不可变版本内永久有效。重跑提取 = 事务内整版本替换，故无 update_time / deleted
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `requirement_item`
(
    `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_version_id` BIGINT       NOT NULL COMMENT '所属文档版本 id',
    `seq`                 INT          NOT NULL COMMENT '版本内序号，从 1 起，展示为 R{seq}',
    `title`               VARCHAR(512) NOT NULL COMMENT '需求短标题',
    `block_id`            VARCHAR(16)  NOT NULL COMMENT '来源块 id，如 B1',
    `heading_path`        JSON         NOT NULL COMMENT '标题路径，JSON 数组',
    `line_start`          INT          NOT NULL COMMENT '来源块起始行，1-based 含',
    `line_end`            INT          NOT NULL COMMENT '来源块结束行，1-based 含',
    `source_quote`        TEXT         NOT NULL COMMENT '支撑需求的原文逐字引文',
    `business_rules`      JSON         NOT NULL COMMENT '业务规则，JSON 字符串数组',
    `uncertainties`       JSON         NOT NULL COMMENT '不确定性 [{type,description,quote}]',
    `create_by`           BIGINT       NOT NULL COMMENT '提取发起人 id',
    `create_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_version_seq` (`document_version_id`, `seq`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='结构化需求条目';

-- ---------------------------------------------------------------------
-- requirement_extraction：提取执行记录，只增不改
-- 每次执行（含失败）追加一条；失败记录用于诊断，成功记录用于模型评估观测
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `requirement_extraction`
(
    `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_version_id` BIGINT        NOT NULL COMMENT '所属文档版本 id',
    `status`              VARCHAR(16)   NOT NULL COMMENT 'SUCCESS / FAILED',
    `model`               VARCHAR(128)           DEFAULT NULL COMMENT '模型名，失败时可能为空',
    `prompt_version`      INT                    DEFAULT NULL COMMENT '提示词版本',
    `block_count`         INT                    DEFAULT NULL COMMENT '切块数',
    `requirement_count`   INT                    DEFAULT NULL COMMENT '提取需求数',
    `error_message`       VARCHAR(1024)          DEFAULT NULL COMMENT '失败原因',
    `duration_ms`         BIGINT        NOT NULL COMMENT '执行耗时毫秒',
    `create_by`           BIGINT        NOT NULL COMMENT '提取发起人 id',
    `create_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '执行时间',
    PRIMARY KEY (`id`),
    KEY `idx_version_id` (`document_version_id`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='需求提取执行记录';

-- ---------------------------------------------------------------------
-- test_skill：测试规范 skill 配置，纯提示词模式
-- content_json 仅存 {"prompt": "..."}；输出字段契约由 asset-ai 代码强制追加，提示词无法改变
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `test_skill`
(
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`        VARCHAR(128) NOT NULL COMMENT '测试规范名称，当前唯一',
    `description` VARCHAR(512)          DEFAULT NULL COMMENT '说明',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / INACTIVE',
    `content_json` JSON         NOT NULL COMMENT '固定结构配置',
    `version_no`  INT          NOT NULL COMMENT '规范版本号，从 1 起',
    `is_latest`   TINYINT      NOT NULL DEFAULT 1 COMMENT '是否最新版本',
    `create_by`   BIGINT       NOT NULL COMMENT '创建人 id',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY uk_test_skill_name_version (name, version_no),
    KEY `idx_test_skill_active` (`status`, `is_latest`, `version_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='测试规范 skill 配置';

-- ---------------------------------------------------------------------
-- test_case_draft：1.3 生成测试用例草稿
-- 重跑生成 = 事务内整版本替换，故需 update_time 记录最后一次替换时间
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `test_case_draft`
(
    `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_version_id` BIGINT       NOT NULL COMMENT '所属文档版本 id',
    `seq`                 INT          NOT NULL COMMENT '版本内序号，从 1 起，展示为 C{seq}',
    `title`               VARCHAR(512) NOT NULL COMMENT '用例标题',
    `preconditions`       JSON         NOT NULL COMMENT '前置条件，JSON 字符串数组',
    `steps`               JSON         NOT NULL COMMENT '步骤，JSON 字符串数组',
    `expected_result`     TEXT         NOT NULL COMMENT '预期结果',
    `priority`            VARCHAR(16)  NOT NULL COMMENT 'P0 / P1 / P2 / P3',
    `case_type`           VARCHAR(32)  NOT NULL COMMENT '正常 / 异常 / 边界 / 回归',
    `risk_points`         JSON         NOT NULL COMMENT '风险点，JSON 字符串数组',
    `requirement_seq`     INT          NOT NULL COMMENT '关联需求 version 内 seq',
    `requirement_title`   VARCHAR(512) NOT NULL COMMENT '关联需求标题快照',
    `requirement_quote`   TEXT         NOT NULL COMMENT '关联需求原文引文快照',
    `requirement_block_id` VARCHAR(16)  NOT NULL COMMENT '关联需求来源块 id',
    `create_by`           BIGINT       NOT NULL COMMENT '首次生成人 id',
    `create_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次生成时间',
    `update_by`           BIGINT       NOT NULL COMMENT '最后生成人 id',
    `update_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后生成时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_draft_version_seq` (`document_version_id`, `seq`),
    KEY `idx_draft_requirement` (`document_version_id`, `requirement_seq`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='测试用例草稿';

-- ---------------------------------------------------------------------
-- test_case_generation：测试用例生成执行记录，只增不改
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `test_case_generation`
(
    `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    `document_version_id` BIGINT        NOT NULL COMMENT '所属文档版本 id',
    `status`              VARCHAR(16)   NOT NULL COMMENT 'SUCCESS / FAILED',
    `test_skill_id`       BIGINT                 DEFAULT NULL COMMENT '本次使用测试规范 id，失败时可能为空',
    `test_skill_version`  INT                    DEFAULT NULL COMMENT '本次使用测试规范版本号，失败时可能为空',
    `model`               VARCHAR(128)           DEFAULT NULL COMMENT '模型名，失败时可能为空',
    `prompt_version`      INT                    DEFAULT NULL COMMENT '生成提示词版本',
    `case_count`          INT                    DEFAULT NULL COMMENT '生成用例数',
    `error_message`       VARCHAR(1024)          DEFAULT NULL COMMENT '失败原因',
    `duration_ms`         BIGINT        NOT NULL COMMENT '执行耗时毫秒',
    `create_by`           BIGINT        NOT NULL COMMENT '生成发起人 id',
    `create_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '执行时间',
    PRIMARY KEY (`id`),
    KEY `idx_case_generation_version` (`document_version_id`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='测试用例生成执行记录';

-- ---------------------------------------------------------------------
-- test_case_review_report：1.4 评审报告执行记录（Review Agent 产出），只增不改
-- 重跑评估 = 追加新记录，最新一条即当前报告；draft_fingerprint 绑定评估时的草稿集，
-- 草稿被编辑/重跑生成后指纹变化，旧报告即失效（审核提交门禁据此拦截）
-- ---------------------------------------------------------------------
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

-- ---------------------------------------------------------------------
-- test_case_review_record：1.4 人工审核记录，一次提交一条，只增不改
-- 审核提交时程序门禁校验：报告指纹与当前草稿一致、覆盖与追溯完整、驳回意见齐全；
-- 本表是第 5 步正式发布保存审核记录的数据来源
-- ---------------------------------------------------------------------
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

-- ---------------------------------------------------------------------
-- test_case_release：1.5 正式发布批次，一次发布一条，只增不改
-- 发布 = 把审核通过的草稿集固化为不可变快照；同一文档版本允许多次发布（改草稿→重审→再发布）
-- review_record_id 唯一键：一条 APPROVED 审核记录只能消费一次，兜底重复/并发发布
-- 当前生效批次 = 同 document_version_id 下 release_no 最大的一条（派生查询，不存 is_current 标记，
--   避免双写不一致；并发由 uk_release_review_record 保证至多一个批次落库）
-- ---------------------------------------------------------------------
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

-- ---------------------------------------------------------------------
-- test_case_snapshot：1.5 正式用例快照，发布时复制自草稿，只增不改
-- 内容七字段 + 需求关联四字段照搬 test_case_draft（快照自证依据，防上游条目替换后追溯断裂）
-- requirement_item_id 供程序化 join 与第二章影响分析；requirement_seq 为版本内序号快照
-- 无 update_time / deleted：资产不可变，演进走新批次，旧快照永久保留
-- ---------------------------------------------------------------------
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

-- ---------------------------------------------------------------------
-- 测试规范种子数据：默认规范，页面可创建 / 编辑自定义提示词
-- ---------------------------------------------------------------------
INSERT INTO `test_skill` (`name`, `description`, `status`, `content_json`, `version_no`, `is_latest`, `create_by`)
VALUES (
    '通用功能需求测试规范',
    '适用于功能/业务流程类需求文档，默认覆盖正向、反向、边界、等价类、状态与场景。',
    'ACTIVE',
    '{"prompt":"你是一名资深测试工程师，只基于输入的结构化需求条目和系统测试规范生成测试用例草稿。\\n\\n输入已经从 PRD / 需求说明 / 接口文档中提取为结构化需求，每条包含 requirement_seq、标题、原文引文、业务规则和不确定性。你无需再次解析原始文档。\\n\\n测试设计策略：\\n1. 正向流程：每个核心需求至少设计 1 条 happy path 用例，前置条件、输入、步骤、预期结果必须与需求一致，并明确成功判定标准。\\n2. 反向异常：对需求中明确写出的校验规则、业务规则、错误提示、权限边界、状态约束，优先设计异常用例；预期结果要明确错误码、提示文案、不写库或不改变状态，不产生副作用。\\n3. 边界值：对输入有长度、范围、数量、上下限、可选/可空等约束时，补边界用例，包含边界内、边界值、刚好超界、空值、未传、0、负值或极大值。\\n4. 等价类：对同类输入可划分有效等价类和无效等价类，选取代表值，减少冗余；边界附近取值可同时作为边界和等价类代表。\\n5. 状态与流程：如果需求涉及状态机、多步骤流程、角色权限，设计从初态到终态、中断/回退、非法状态下操作、越权访问、角色切换后的可见性与操作范围。\\n6. 用户场景：对功能类需求，可从需求中归纳 2-3 个典型用户目标或业务场景，设计一条或多条场景用例，覆盖主流程与常见分支。\\n7. 优先级和类型：核心正常路径、关键校验与错误码通常为 P0；边界和次要异常为 P1 或 P2；用例类型要能看出正向、异常、边界、回归等策略。\\n\\n质量自检：\\n- 每个核心需求是否至少有一条正向用例？\\n- 关键输入与约束是否都有反向或异常用例？\\n- 有范围/长度/数量/状态限制的需求是否有边界用例？\\n- 用例是否明确类型和优先级？"}',
    1,
    1,
    1
)
ON DUPLICATE KEY UPDATE
    description = VALUES(description),
    status = VALUES(status),
    content_json = VALUES(content_json),
    version_no = VALUES(version_no),
    is_latest = VALUES(is_latest),
    create_by = VALUES(create_by);
