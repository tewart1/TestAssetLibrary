package com.asset.biz.service;

import com.asset.biz.bo.TestCaseGenerationResultBO;

/**
 * 1.3 测试用例草稿生成编排契约。
 */
public interface TestCaseDraftService {

    /** 按指定内置测试规范同步生成草稿。成功整版本替换；失败落 FAILED 记录后抛 BizException。 */
    TestCaseGenerationResultBO generate(Long versionId, Long testSkillId);

    /** 查询当前生效草稿 + 最近一次生成执行摘要；从未生成时 status 为 null */
    TestCaseGenerationResultBO getDrafts(Long versionId);
}
