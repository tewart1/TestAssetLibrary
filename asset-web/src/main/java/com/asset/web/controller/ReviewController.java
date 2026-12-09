package com.asset.web.controller;

import com.asset.biz.bo.PageBO;
import com.asset.biz.bo.ReviewOverviewBO;
import com.asset.biz.bo.ReviewRecordBO;
import com.asset.biz.bo.ReviewReportBO;
import com.asset.biz.bo.TestCaseDraftBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.common.PageQuery;
import com.asset.biz.param.ReviewSubmitParam;
import com.asset.biz.service.ReviewReportService;
import com.asset.biz.service.ReviewService;
import com.asset.web.common.ServiceResult;
import com.asset.web.query.ReviewSubmitQuery;
import com.asset.web.vo.PageVO;
import com.asset.web.vo.ReviewOverviewVO;
import com.asset.web.vo.ReviewRecordVO;
import com.asset.web.vo.ReviewReportVO;
import com.asset.web.vo.TestCaseDraftVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 1.4 待审核与人工确认入口。触发评估为同步长请求（Agent 多轮工具调用），
 * 聚合视图与提交审核为普通请求。
 */
@Slf4j
@RestController
@RequestMapping("/api/documents/versions")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewReportService reviewReportService;
    private final ReviewService reviewService;

    /**
     * 审核页聚合视图：草稿当前页 + 需求依据 + 评审报告 + 最新审核记录。
     * 指纹与提交门禁依赖全量草稿，分页只作用于草稿展示。
     *
     * @param versionId 文档版本 id
     * @param page     分页参数
     * @return 审核页聚合视图
     */
    @GetMapping("/{versionId}/review")
    public ServiceResult<ReviewOverviewVO> overview(@PathVariable Long versionId, PageQuery page) {
        String check = page.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }
        ReviewOverviewVO vo = BeanUtilX.map(reviewService.getOverview(versionId, page), ReviewOverviewVO::new,
                (s, t) -> {
                    t.setDrafts(toDraftPage(s.getDrafts()));
                    t.setReport(s.getReport() == null ? null : toReportVO(s.getReport()));
                    t.setLatestReview(s.getLatestReview() == null ? null : toRecordVO(s.getLatestReview()));
                });
        return ServiceResult.success(vo);
    }

    /**
     * 触发 Review Agent 评估当前草稿集（生成成功后前端自动调用，也可手动重跑）。
     *
     * @param versionId 文档版本 id
     * @return 评审报告
     */
    @PostMapping("/{versionId}/review-report")
    public ServiceResult<ReviewReportVO> review(@PathVariable Long versionId) {
        return ServiceResult.success(toReportVO(reviewReportService.review(versionId)));
    }

    /**
     * 提交人工审核；门禁校验（报告未过期 / 覆盖 / 追溯）失败由全局异常处理统一返回。
     *
     * @param versionId 文档版本 id
     * @param query     提交审核入参
     * @return 审核记录
     */
    @PostMapping("/{versionId}/review-submit")
    public ServiceResult<ReviewRecordVO> submit(@PathVariable Long versionId,
                                               @RequestBody ReviewSubmitQuery query) {
        if (query == null) {
            return ServiceResult.fail("参数错误，请求体不能为空");
        }
        String check = query.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }
        ReviewSubmitParam param = BeanUtilX.map(query, ReviewSubmitParam::new,
                (s, t) -> t.setCaseDecisions(BeanUtilX.mapList(
                        s.getCaseDecisions(), ReviewSubmitParam.CaseDecision::new)));
        return ServiceResult.success(toRecordVO(reviewService.submit(versionId, param)));
    }

    /**
     * 草稿分页 BO → VO：分页元信息同名拷贝，当前页草稿逐条转换。
     *
     * @param page 草稿分页 BO，为 null 时返回 null
     * @return 草稿分页 VO
     */
    private PageVO<TestCaseDraftVO> toDraftPage(PageBO<TestCaseDraftBO> page) {
        if (page == null) {
            return null;
        }
        PageVO<TestCaseDraftVO> vo = new PageVO<>(page.getPageNum(), page.getPageSize());
        vo.setTotal(page.getTotal());
        vo.setRecords(BeanUtilX.mapList(page.getRecords(), TestCaseDraftVO::new));
        return vo;
    }

    /**
     * 必要例外：coverage / findings / uncertaintyRisks 元素类型 BO/VO 不一致，同名拷贝后需逐层转换。
     *
     * @param bo 评审报告 BO
     * @return 评审报告 VO
     */
    private ReviewReportVO toReportVO(ReviewReportBO bo) {
        return BeanUtilX.map(bo, ReviewReportVO::new, (s, t) -> {
            t.setCoverage(BeanUtilX.mapList(s.getCoverage(), ReviewReportVO.CoverageVO::new));
            t.setFindings(BeanUtilX.mapList(s.getFindings(), ReviewReportVO.FindingVO::new));
            t.setUncertaintyRisks(BeanUtilX.mapList(
                    s.getUncertaintyRisks(), ReviewReportVO.UncertaintyRiskVO::new));
        });
    }

    /**
     * 必要例外：caseDecisions 元素类型 BO/VO 不一致，同名拷贝后需逐层转换。
     *
     * @param bo 审核记录 BO
     * @return 审核记录 VO
     */
    private ReviewRecordVO toRecordVO(ReviewRecordBO bo) {
        return BeanUtilX.map(bo, ReviewRecordVO::new, (s, t) -> t.setCaseDecisions(
                BeanUtilX.mapList(s.getCaseDecisions(), ReviewRecordVO.CaseDecisionVO::new)));
    }
}
