package com.asset.biz.service;

import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.param.TestSkillSaveParam;

import java.util.List;

/**
 * 测试规范服务接口。纯提示词模式：页面可创建 / 编辑自定义提示词，停用。
 */
public interface TestSkillService {

    /**
     * 查询当前 active 且最新的测试规范列表。
     *
     * @return 测试规范列表
     */
    List<TestSkillBO> listActive();

    /**
     * 查询指定 active 规范；不存在抛 TEST_SKILL_NOT_FOUND。
     *
     * @param id 测试规范 id
     * @return 测试规范 BO
     */
    TestSkillBO getActiveByIdOrThrow(Long id);

    /**
     * 创建测试规范；重名抛 TEST_SKILL_NAME_DUPLICATED。
     *
     * @param param 创建入参
     * @return 创建后的测试规范 BO
     */
    TestSkillBO create(TestSkillSaveParam param);

    /**
     * 编辑测试规范：插入新版本行，旧版本行退出 latest。
     *
     * @param id    测试规范 id
     * @param param 编辑入参
     * @return 编辑后的测试规范 BO
     */
    TestSkillBO update(Long id, TestSkillSaveParam param);

    /**
     * 查询规范详情（含 prompt，供编辑回填）；不存在抛 TEST_SKILL_NOT_FOUND。
     *
     * @param id 测试规范 id
     * @return 测试规范 BO
     */
    TestSkillBO getDetail(Long id);

    /**
     * 停用测试规范。
     *
     * @param id 测试规范 id
     */
    void disable(Long id);
}
