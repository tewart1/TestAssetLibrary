package com.asset.web.converter;

import com.asset.biz.bo.ExtractionResultBO;
import com.asset.biz.bo.RequirementBO;
import com.asset.biz.bo.RequirementPageBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.web.vo.ExtractionResultVO;
import com.asset.web.vo.PageVO;
import com.asset.web.vo.RequirementPageVO;
import com.asset.web.vo.RequirementVO;
import com.asset.web.vo.UncertaintyVO;

import java.util.List;

/**
 * 需求提取域 BO → VO 转换器：集中承接 Controller 出参装配，
 * Controller 只保留端点方法，避免转换私有方法在多个 Controller 膨胀。
 */
public final class RequirementConverter {

    private RequirementConverter() {
    }

    /** 提取结果 BO → VO：同名字段拷贝，uncertainties 嵌套类型不一致需逐层转换 */
    public static ExtractionResultVO toResultVO(ExtractionResultBO bo) {
        ExtractionResultVO vo = BeanUtilX.map(bo, ExtractionResultVO.class);
        if (vo == null) {
            return null;
        }
        vo.setRequirements(requirementVOs(bo.getRequirements()));
        return vo;
    }

    /** 分页结果 BO → VO：摘要同名拷贝 + 当前页条目转换 */
    public static RequirementPageVO toPageVO(RequirementPageBO bo) {
        RequirementPageVO vo = BeanUtilX.map(bo, RequirementPageVO.class);
        if (vo == null) {
            return null;
        }
        vo.setPage(PageVO.of(bo.getPage(), requirementVOs(bo.getPage().getRecords())));
        return vo;
    }

    /** 需求条目列表 → VO 列表：同名拷贝 + uncertainties 嵌套重设 */
    private static List<RequirementVO> requirementVOs(List<RequirementBO> records) {
        return BeanUtilX.mapList(records, RequirementVO.class)
                .stream().map(RequirementConverter::fillUncertainties).toList();
    }

    /** 必要例外：uncertainties 元素类型 BO/VO 不一致，BeanUtilX 无法整列表拷贝，需重设 */
    private static RequirementVO fillUncertainties(RequirementVO vo) {
        vo.setUncertainties(BeanUtilX.mapList(
                vo.getUncertainties() == null ? List.of() : vo.getUncertainties(),
                UncertaintyVO.class));
        return vo;
    }
}
