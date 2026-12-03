package com.asset.web.controller;

import com.asset.biz.bo.TestCaseDraftBO;
import com.asset.biz.bo.TestCaseGenerationResultBO;
import com.asset.biz.service.TestCaseDraftService;
import com.asset.web.common.ServiceResult;
import com.asset.web.query.TestCaseGenerateQuery;
import com.asset.web.vo.TestCaseDraftVO;
import com.asset.web.vo.TestCaseGenerationVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 1.3 测试用例草稿生成入口。生成同步长请求，与查询接口分离。
 */
@RestController
@RequestMapping("/api/documents/versions")
@RequiredArgsConstructor
public class TestCaseController {

    private final TestCaseDraftService draftService;

    /** 手动同步生成测试用例草稿，失败由全局异常处理统一返回 */
    @PostMapping("/{versionId}/test-cases/generate")
    public ServiceResult<TestCaseGenerationVO> generate(@PathVariable Long versionId,
                                                        @RequestBody TestCaseGenerateQuery query) {
        if (query == null || query.getTestSkillId() == null) {
            throw new com.asset.biz.common.BizException(
                    com.asset.biz.common.ErrorCodes.PARAM_INVALID, "testSkillId 不能为空");
        }
        return ServiceResult.ok(toVO(draftService.generate(versionId, query.getTestSkillId())));
    }

    /** 查询当前生效测试用例草稿与最近一次生成摘要 */
    @GetMapping("/{versionId}/test-cases")
    public ServiceResult<TestCaseGenerationVO> drafts(@PathVariable Long versionId) {
        return ServiceResult.ok(toVO(draftService.getDrafts(versionId)));
    }

    /** 生成结果 BO → VO，包含最近执行摘要与草稿列表 */
    private TestCaseGenerationVO toVO(TestCaseGenerationResultBO bo) {
        List<TestCaseDraftVO> drafts = bo.getDrafts().stream()
                .map(this::toVO)
                .toList();
        return TestCaseGenerationVO.builder()
                .versionId(bo.getVersionId())
                .status(bo.getStatus())
                .testSkillId(bo.getTestSkillId())
                .testSkillVersion(bo.getTestSkillVersion())
                .model(bo.getModel())
                .promptVersion(bo.getPromptVersion())
                .caseCount(bo.getCaseCount())
                .errorMessage(bo.getErrorMessage())
                .durationMs(bo.getDurationMs())
                .generationTime(bo.getGenerationTime())
                .drafts(drafts)
                .build();
    }

    /** 草稿 BO → VO */
    private TestCaseDraftVO toVO(TestCaseDraftBO bo) {
        return TestCaseDraftVO.builder()
                .seq(bo.getSeq())
                .title(bo.getTitle())
                .preconditions(bo.getPreconditions())
                .steps(bo.getSteps())
                .expectedResult(bo.getExpectedResult())
                .priority(bo.getPriority())
                .caseType(bo.getCaseType())
                .riskPoints(bo.getRiskPoints())
                .requirementSeq(bo.getRequirementSeq())
                .requirementTitle(bo.getRequirementTitle())
                .requirementQuote(bo.getRequirementQuote())
                .requirementBlockId(bo.getRequirementBlockId())
                .createTime(bo.getCreateTime())
                .updateTime(bo.getUpdateTime())
                .build();
    }
}
