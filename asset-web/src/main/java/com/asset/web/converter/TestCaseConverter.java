package com.asset.web.converter;

import com.asset.biz.bo.TestCaseDraftBO;
import com.asset.biz.bo.TestCaseDraftPageBO;
import com.asset.biz.bo.TestCaseGenerationResultBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.web.vo.PageVO;
import com.asset.web.vo.TestCaseDraftVO;
import com.asset.web.vo.TestCaseGenerationVO;
import com.asset.web.vo.TestCasePageVO;

/**
 * 测试用例域 BO → VO 转换器：集中承接 Controller 出参装配，
 * Controller 只保留端点方法，避免转换私有方法在多个 Controller 膨胀。
 */
public final class TestCaseConverter {

    private TestCaseConverter() {
    }

    /** 生成结果 BO → VO：同名字段拷贝 + 草稿列表逐条转换 */
    public static TestCaseGenerationVO toGenerationVO(TestCaseGenerationResultBO bo) {
        TestCaseGenerationVO vo = BeanUtilX.map(bo, TestCaseGenerationVO.class);
        if (vo == null) {
            return null;
        }
        vo.setDrafts(BeanUtilX.mapList(bo.getDrafts(), TestCaseDraftVO.class));
        return vo;
    }

    /** 分页结果 BO → VO：摘要同名字段拷贝，当前页草稿经 PageVO.of 通用转换 */
    public static TestCasePageVO toPageVO(TestCaseDraftPageBO bo) {
        TestCasePageVO vo = BeanUtilX.map(bo, TestCasePageVO.class);
        if (vo == null) {
            return null;
        }
        vo.setPage(PageVO.of(bo.getPage(), TestCaseDraftVO.class));
        return vo;
    }

    /** 草稿 BO → VO：同名字段完整对应，直接整体拷贝 */
    public static TestCaseDraftVO toDraftVO(TestCaseDraftBO bo) {
        return BeanUtilX.map(bo, TestCaseDraftVO.class);
    }
}
