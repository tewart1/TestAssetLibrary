-- ---------------------------------------------------------------------
-- 1.3 skill 纯提示词化重构迁移（人工一次性执行）
-- 前置：存量库已按旧版 schema.sql 建表并种入旧结构 content_json
-- ---------------------------------------------------------------------

-- 1. 唯一键调整：原 uk_test_skill_name(name) 与"同名多版本共存、旧行 is_latest=0 保留"的
--    版本模型冲突（编辑 = 插入新版本行），改为 (name, version_no)
ALTER TABLE `test_skill`
    DROP KEY `uk_test_skill_name`,
    ADD UNIQUE KEY `uk_test_skill_name_version` (`name`, `version_no`);

-- 2. 旧结构 content_json → 纯提示词结构：抽取旧 prompt，丢弃 templateKey / strategies /
--    qualityRules 等结构化字段（输出契约改由 asset-ai 代码强制追加）
UPDATE `test_skill`
SET content_json = JSON_OBJECT('prompt', JSON_UNQUOTE(JSON_EXTRACT(content_json, '$.prompt')))
WHERE JSON_VALID(content_json)
  AND JSON_EXTRACT(content_json, '$.templateKey') IS NOT NULL;

-- 注意：执行本迁移后请勿再整体重跑旧版 schema.sql 种子段；若该规范已被编辑出更高版本，
-- 重跑会把 v1 行重新置回 is_latest=1 造成双 latest。
