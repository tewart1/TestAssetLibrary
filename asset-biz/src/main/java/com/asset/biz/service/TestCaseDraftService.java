package com.asset.biz.service;

import com.asset.biz.bo.TestCaseDraftBO;
import com.asset.biz.bo.TestCaseDraftPageBO;
import com.asset.biz.bo.TestCaseGenerationResultBO;
import com.asset.biz.common.PageQuery;
import com.asset.biz.param.DraftUpdateParam;

/**
 * 1.3 测试用例草稿生成编排契约；含 1.4 人工审核阶段的单条编辑。
 */
public interface TestCaseDraftService {

    /** 按指定内置测试规范同步生成草稿。成功整版本替换；失败落 FAILED 记录后抛 BizException。 */
    TestCaseGenerationResultBO generate(Long versionId, Long testSkillId);

    /** 查询当前生效草稿 + 最近一次生成执行摘要；从未生成时 status 为 null */
    TestCaseGenerationResultBO getDrafts(Long versionId);

    /**
     * 分页查询草稿 + 最近一次生成执行摘要（列表页接口）。
     *
     * @param versionId 文档版本 id
     * @param page      分页参数（继承分页基类）
     * @return 摘要 + 当前页草稿
     */
    TestCaseDraftPageBO pageDrafts(Long versionId, PageQuery page);

    /** 人工审核阶段单条编辑。编辑后草稿集指纹变化，当前评审报告即失效，需重新评估。 */
    TestCaseDraftBO updateDraft(Long versionId, Integer seq, DraftUpdateParam param);
}
