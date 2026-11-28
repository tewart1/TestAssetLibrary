package com.asset.web.controller;

import com.asset.biz.bo.ExtractionResultBO;
import com.asset.biz.service.RequirementExtractionService;
import com.asset.web.common.ServiceResult;
import com.asset.web.vo.ExtractionResultVO;
import com.asset.web.vo.RequirementVO;
import com.asset.web.vo.UncertaintyVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 1.2 结构化需求入口。提取为同步长请求（分钟级），与毫秒级上传接口分离；
 * 失败统一抛 BizException 由全局异常收口，前端可据错误码引导重试。
 */
@RestController
@RequestMapping("/api/documents/versions")
@RequiredArgsConstructor
public class RequirementController {

    private final RequirementExtractionService extractionService;

    /** 同步提取（可重复调用，重跑整版本替换）；仅 v1 开放 */
    @PostMapping("/{versionId}/extract")
    public ServiceResult<ExtractionResultVO> extract(@PathVariable Long versionId) {
        return ServiceResult.ok(toVO(extractionService.extract(versionId)));
    }

    /** 当前生效需求条目 + 最近一次执行摘要 */
    @GetMapping("/{versionId}/requirements")
    public ServiceResult<ExtractionResultVO> requirements(@PathVariable Long versionId) {
        return ServiceResult.ok(toVO(extractionService.getRequirements(versionId)));
    }

    private ExtractionResultVO toVO(ExtractionResultBO bo) {
        List<RequirementVO> requirements = bo.getRequirements().stream()
                .map(req -> RequirementVO.builder()
                        .seq(req.getSeq())
                        .title(req.getTitle())
                        .blockId(req.getBlockId())
                        .headingPath(req.getHeadingPath())
                        .lineStart(req.getLineStart())
                        .lineEnd(req.getLineEnd())
                        .sourceQuote(req.getSourceQuote())
                        .businessRules(req.getBusinessRules())
                        .acceptanceCriteria(req.getAcceptanceCriteria())
                        .uncertainties(req.getUncertainties().stream()
                                .map(unc -> UncertaintyVO.builder()
                                        .type(unc.getType())
                                        .description(unc.getDescription())
                                        .quote(unc.getQuote())
                                        .build())
                                .toList())
                        .build())
                .toList();
        return ExtractionResultVO.builder()
                .versionId(bo.getVersionId())
                .status(bo.getStatus())
                .model(bo.getModel())
                .promptVersion(bo.getPromptVersion())
                .blockCount(bo.getBlockCount())
                .requirementCount(bo.getRequirementCount())
                .errorMessage(bo.getErrorMessage())
                .durationMs(bo.getDurationMs())
                .extractionTime(bo.getExtractionTime())
                .requirements(requirements)
                .build();
    }
}
