package com.asset.web.controller;

import com.asset.biz.common.PageQuery;
import com.asset.biz.service.RequirementExtractionService;
import com.asset.web.common.ServiceResult;
import com.asset.web.converter.RequirementConverter;
import com.asset.web.vo.ExtractionResultVO;
import com.asset.web.vo.RequirementPageVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 1.2 结构化需求入口。提取为同步长请求（分钟级），与毫秒级上传接口分离；
 * 失败统一抛 BizException 由全局异常收口，前端可据错误码引导重试。
 * 出入参装配集中在 RequirementConverter。
 */
@RestController
@RequestMapping("/api/documents/versions")
@RequiredArgsConstructor
public class RequirementController {

    private final RequirementExtractionService extractionService;

    /** 同步提取（可重复调用，重跑整版本替换）；仅 v1 开放；返回全量结果供提取完成页展示 */
    @PostMapping("/{versionId}/extract")
    public ServiceResult<ExtractionResultVO> extract(@PathVariable Long versionId) {
        return ServiceResult.ok(RequirementConverter.toResultVO(extractionService.extract(versionId)));
    }

    /**
     * 分页查询当前生效需求条目 + 最近一次执行摘要。
     * 分页参数继承分页基类 PageQuery，由查询串绑定；不合法由全局异常收口返回。
     */
    @GetMapping("/{versionId}/requirements")
    public ServiceResult<RequirementPageVO> requirements(@PathVariable Long versionId, PageQuery page) {
        // Controller 侧先校验分页参数，Service 会复核
        page.check();
        return ServiceResult.ok(RequirementConverter.toPageVO(extractionService.pageRequirements(versionId, page)));
    }
}
