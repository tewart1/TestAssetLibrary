package com.asset.biz.hash;

import com.asset.biz.bo.TestCaseDraftBO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 草稿集指纹：确定性（同一草稿集恒同值）、敏感性（任一字段变化即变值）、格式（64 位小写十六进制）。
 */
class DraftFingerprintCalculatorTest {

    private TestCaseDraftBO draft(int seq, String title) {
        TestCaseDraftBO draft = new TestCaseDraftBO();
        draft.setSeq(seq);
        draft.setTitle(title);
        draft.setPreconditions(List.of("已打开登录页"));
        draft.setSteps(List.of("输入错误密码", "点击登录"));
        draft.setExpectedResult("提示账号或密码错误");
        draft.setPriority("P1");
        draft.setCaseType("异常");
        draft.setRiskPoints(List.of());
        draft.setRequirementSeq(1);
        draft.setRequirementTitle("登录失败提示");
        draft.setRequirementQuote("引文");
        draft.setRequirementBlockId("B1");
        return draft;
    }

    @Test
    @DisplayName("确定性：同一草稿集两次计算结果一致，且为 64 位小写十六进制")
    void deterministic() {
        List<TestCaseDraftBO> drafts = List.of(draft(1, "用例一"), draft(2, "用例二"));

        String first = DraftFingerprintCalculator.fingerprintOf(drafts);
        String second = DraftFingerprintCalculator.fingerprintOf(drafts);

        assertEquals(first, second);
        assertEquals(64, first.length());
        assertTrue(first.matches("[0-9a-f]{64}"));
    }

    @Test
    @DisplayName("敏感性：任一可编辑字段变化 → 指纹变化")
    void sensitiveToEdit() {
        String base = DraftFingerprintCalculator.fingerprintOf(List.of(draft(1, "用例一")));
        String edited = DraftFingerprintCalculator.fingerprintOf(List.of(draft(1, "用例一（修改）")));
        assertNotEquals(base, edited);
    }

    @Test
    @DisplayName("敏感性：草稿顺序（seq 绑定内容）变化 → 指纹变化")
    void sensitiveToSeq() {
        String base = DraftFingerprintCalculator.fingerprintOf(
                List.of(draft(1, "用例一"), draft(2, "用例二")));
        String swapped = DraftFingerprintCalculator.fingerprintOf(
                List.of(draft(2, "用例一"), draft(1, "用例二")));
        assertNotEquals(base, swapped);
    }

    @Test
    @DisplayName("空草稿集：恒定可比较（空串哈希）")
    void emptySetStable() {
        assertEquals(DraftFingerprintCalculator.fingerprintOf(List.of()),
                DraftFingerprintCalculator.fingerprintOf(List.of()));
    }
}
