package com.asset.biz.hash;

import com.asset.biz.bo.TestCaseDraftBO;

import java.util.List;

/**
 * 草稿集指纹：对全部用例草稿的确定性序列化做 SHA-256（复用 {@link HashCalculator} 收口）。
 *
 * <p>用途：把「评审报告 / 审核记录」与「草稿集」绑定。草稿被编辑或重跑生成后指纹变化，
 * 旧报告即失效（审核提交门禁据此拦截），防止用户基于针对旧草稿的报告做出发布决定。
 *
 * <p>序列化规则是跨调用一致性的硬契约：字段顺序 = 草稿 seq 升序，字段间以 \n 分隔，
 * 列表项以 \u0001 分隔（需求文本不可能出现的控制字符，防内容拼接歧义）。
 * 改动序列化规则 = 全部既有指纹失效，按破坏性变更处理。
 */
public final class DraftFingerprintCalculator {

    private static final char ITEM_SEP = '\u0001';

    private DraftFingerprintCalculator() {
    }

    /** 计算草稿集指纹。空草稿集返回空串的哈希（与空文件语义一致，恒定可比较）。 */
    public static String fingerprintOf(List<TestCaseDraftBO> drafts) {
        StringBuilder sb = new StringBuilder();
        for (TestCaseDraftBO draft : drafts) {
            List<String> preconditions = draft.getPreconditions() == null
                    ? List.<String>of() : draft.getPreconditions();
            List<String> steps = draft.getSteps() == null
                    ? List.<String>of() : draft.getSteps();
            List<String> riskPoints = draft.getRiskPoints() == null
                    ? List.<String>of() : draft.getRiskPoints();
            append(sb, draft.getSeq() == null ? "" : String.valueOf(draft.getSeq()));
            append(sb, draft.getTitle() == null ? "" : draft.getTitle());
            append(sb, preconditions);
            append(sb, steps);
            append(sb, draft.getExpectedResult() == null ? "" : draft.getExpectedResult());
            append(sb, draft.getPriority() == null ? "" : draft.getPriority());
            append(sb, draft.getCaseType() == null ? "" : draft.getCaseType());
            append(sb, riskPoints);
            append(sb, draft.getRequirementSeq() == null ? "" : String.valueOf(draft.getRequirementSeq()));
            sb.append('\n');
        }
        return HashCalculator.sha256OfText(sb.toString());
    }

    private static void append(StringBuilder sb, String value) {
        sb.append(value).append(ITEM_SEP);
    }

    private static void append(StringBuilder sb, List<String> values) {
        for (String value : values) {
            sb.append(value).append(ITEM_SEP);
        }
    }
}
