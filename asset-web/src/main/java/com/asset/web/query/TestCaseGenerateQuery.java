package com.asset.web.query;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import lombok.Data;

/**
 * 生成测试用例草稿入参。
 */
@Data
public class TestCaseGenerateQuery {

    /** 使用的测试规范 id */
    private Long testSkillId;

    /**
     * 入参校验：不合法直接抛 PARAM_INVALID，由全局异常收口返回失败信息。
     */
    public void check() {
        if (testSkillId == null || testSkillId < 1) {
            throw new BizException(ErrorCodes.PARAM_INVALID, "testSkillId 不能为空");
        }
    }
}
