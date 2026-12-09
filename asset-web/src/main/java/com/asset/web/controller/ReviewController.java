package com.asset.web.controller;

import com.asset.biz.common.PageQuery;
import com.asset.biz.service.ReviewReportService;
import com.asset.biz.service.ReviewService;
import com.asset.web.common.ServiceResult;
import com.asset.web.converter.ReviewConverter;
import com.asset.web.query.ReviewSubmitQuery;
import com.asset.web.vo.ReviewOverviewVO;
import com.asset.web.vo.ReviewRecordVO;
import com.asset.web.vo.ReviewReportVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 1.4 待审核与人工确认入口。触发评估为同步长请求（Agent 多轮工具调用），
 * 聚合视图与提交审核为普通请求。出入参装配集中在 ReviewConverter。
 */
@RestController
@RequestMapping("/api/documents/versions")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewReportService reviewReportService;
    private final ReviewService reviewService;

    /**
     * 审核页聚合视图：草稿当前页 + 需求依据 + 评审报告 + 最新审核记录。
     * 指纹与提交门禁依赖全量草稿，分页只作用于草稿展示。
     */
    @GetMapping("/{versionId}/review")
    public ServiceResult<ReviewOverviewVO> overview(@PathVariable Long versionId, PageQuery page) {
        // Controller 侧先校验分页参数，Service 会复核
        page.check();
        return ServiceResult.ok(ReviewConverter.toOverviewVO(reviewService.getOverview(versionId, page)));
    }

    /** 触发 Review Agent 评估当前草稿集（生成成功后前端自动调用，也可手动重跑） */
    @PostMapping("/{versionId}/review-report")
    public ServiceResult<ReviewReportVO> review(@PathVariable Long versionId) {
        return ServiceResult.ok(ReviewConverter.toReportVO(reviewReportService.review(versionId)));
    }

    /** 提交人工审核；门禁校验（报告未过期 / 覆盖 / 追溯）失败由全局异常处理统一返回 */
    @PostMapping("/{versionId}/review-submit")
    public ServiceResult<ReviewRecordVO> submit(@PathVariable Long versionId, @RequestBody ReviewSubmitQuery query) {
        // Controller 侧先校验入参，Service 会复核
        if (query != null) {
            query.check();
        }
        return ServiceResult.ok(ReviewConverter.toRecordVO(reviewService.submit(versionId, ReviewConverter.toParam(query))));
    }
}
