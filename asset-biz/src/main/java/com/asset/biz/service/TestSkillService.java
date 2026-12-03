package com.asset.biz.service;

import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.param.TestSkillSaveParam;

import java.util.List;

/**
 * 测试规范 skill 契约。纯提示词模式：页面可创建 / 编辑自定义提示词，停用。
 */
public interface TestSkillService {

    /** 当前 active 且最新的测试规范列表 */
    List<TestSkillBO> listActive();

    /** 查询指定 active 规范；不存在抛 TEST_SKILL_NOT_FOUND */
    TestSkillBO getActiveByIdOrThrow(Long id);

    /** 创建测试规范；重名抛 TEST_SKILL_NAME_DUPLICATED */
    TestSkillBO create(TestSkillSaveParam param);

    /** 编辑测试规范：插入新版本行，旧版本行退出 latest */
    TestSkillBO update(Long id, TestSkillSaveParam param);

    /** 查询规范详情（含 prompt，供编辑回填）；不存在抛 TEST_SKILL_NOT_FOUND */
    TestSkillBO getDetail(Long id);

    /** 停用测试规范 */
    void disable(Long id);
}
