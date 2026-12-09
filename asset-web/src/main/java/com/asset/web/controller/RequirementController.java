package com.asset.web.controller;

import com.asset.biz.bo.ExtractionResultBO;
import com.asset.biz.bo.PageBO;
import com.asset.biz.bo.RequirementBO;
import com.asset.biz.bo.RequirementPageBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.common.PageQuery;
import com.asset.biz.service.RequirementExtractionService;
import com.asset.web.common.ServiceResult;
import com.asset.web.vo.ExtractionResultVO;
import com.asset.web.vo.PageVO;
import com.asset.web.vo.RequirementPageVO;
import com.asset.web.vo.RequirementVO;
import com.asset.web.vo.UncertaintyVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 1.2 结构化需求入口。提取为同步长请求（分钟级），与毫秒级上传接口分离；
 * 失败由全局异常处理收口，前端可据错误码引导重试。
 */
@Slf4j
@RestController
@RequestMapping("/api/documents/versions")
@RequiredArgsConstructor
public class RequirementController {

    private final RequirementExtractionService extractionService;

    /**
     * 同步提取（可重复调用，重跑整版本替换）；仅 v1 开放；返回全量结果供提取完成页展示。
     *
     * @param versionId 文档版本 id
     * @return 提取结果
     */
    @PostMapping("/{versionId}/extract")
    public ServiceResult<ExtractionResultVO> extract(@PathVariable Long versionId) {
        ExtractionResultVO vo = BeanUtilX.map(extractionService.extract(versionId), ExtractionResultVO::new,
                (s, t) -> t.setRequirements(toRequirementVOs(s.getRequirements())));
        return ServiceResult.success(vo);
    }

    /**
     * 分页查询当前生效需求条目 + 最近一次执行摘要。
     * 分页参数继承分页基类 PageQuery，由查询串绑定；不合法直接返回失败结果。
     *
     * @param versionId 文档版本 id
     * @param page     分页参数
     * @return 需求分页结果
     */
    @GetMapping("/{versionId}/requirements")
    public ServiceResult<RequirementPageVO> requirements(@PathVariable Long versionId, PageQuery page) {
        String check = page.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }
        RequirementPageVO vo = BeanUtilX.map(extractionService.pageRequirements(versionId, page),
                RequirementPageVO::new, (s, t) -> t.setPage(toRequirementPage(s.getPage())));
        return ServiceResult.success(vo);
    }

    /**
     * 需求分页 BO → VO：分页元信息同名拷贝，当前页需求逐条转换。
     *
     * @param page 需求分页 BO，为 null 时返回 null
     * @return 需求分页 VO
     */
    private PageVO<RequirementVO> toRequirementPage(PageBO<RequirementBO> page) {
        if (page == null) {
            return null;
        }
        PageVO<RequirementVO> vo = new PageVO<>(page.getPageNum(), page.getPageSize());
        vo.setTotal(page.getTotal());
        vo.setRecords(toRequirementVOs(page.getRecords()));
        return vo;
    }

    /**
     * 必要例外：uncertainties 元素类型 BO/VO 不一致，同名拷贝后需逐层转换。
     *
     * @param requirements 需求 BO 列表
     * @return 需求 VO 列表
     */
    private List<RequirementVO> toRequirementVOs(List<RequirementBO> requirements) {
        return BeanUtilX.mapList(requirements, RequirementVO::new,
                (s, t) -> t.setUncertainties(BeanUtilX.mapList(s.getUncertainties(), UncertaintyVO::new)));
    }
}
