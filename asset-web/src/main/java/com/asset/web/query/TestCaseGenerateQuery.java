package com.asset.web.query;

import lombok.Data;

/**
 * 生成测试用例草稿入参。
 */
@Data
public class TestCaseGenerateQuery {

    /**
     * 使用的测试规范 id
     */
    private Long testSkillId;

    /**
     * 入参校验（Controller 调用，返回错误信息，null 表示通过）。
     *
     * @return 错误信息，null 表示通过
     */
    public String check() {
        if (testSkillId == null || testSkillId < 1) {
            return "参数错误，testSkillId 不能为空";
        }
        return null;
    }
}
