package com.asset.web.controller;

import com.asset.biz.bo.PageBO;
import com.asset.biz.bo.TestCaseDraftBO;
import com.asset.biz.bo.TestCaseDraftPageBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.common.PageQuery;
import com.asset.biz.param.DraftUpdateParam;
import com.asset.biz.service.TestCaseDraftService;
import com.asset.web.common.ServiceResult;
import com.asset.web.query.TestCaseDraftUpdateQuery;
import com.asset.web.query.TestCaseGenerateQuery;
import com.asset.web.vo.PageVO;
import com.asset.web.vo.TestCaseDraftVO;
import com.asset.web.vo.TestCaseGenerationVO;
import com.asset.web.vo.TestCasePageVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 1.3 测试用例草稿生成入口。生成同步长请求，与查询接口分离。
 */
@Slf4j
@RestController
@RequestMapping("/api/documents/versions")
@RequiredArgsConstructor
public class TestCaseController {

    private final TestCaseDraftService draftService;

    /**
     * 手动同步生成测试用例草稿，失败由全局异常处理统一返回；返回全量结果供生成完成页展示。
     *
     * @param versionId 文档版本 id
     * @param query     生成入参（指定测试规范）
     * @return 生成结果
     */
    @PostMapping("/{versionId}/test-cases/generate")
    public ServiceResult<TestCaseGenerationVO> generate(@PathVariable Long versionId,
                                                       @RequestBody TestCaseGenerateQuery query) {
        if (query == null) {
            return ServiceResult.fail("参数错误，请求体不能为空");
        }
        String check = query.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }

        TestCaseGenerationVO vo = BeanUtilX.map(
                draftService.generate(versionId, query.getTestSkillId()), TestCaseGenerationVO::new,
                (s, t) -> t.setDrafts(BeanUtilX.mapList(s.getDrafts(), TestCaseDraftVO::new)));
        return ServiceResult.success(vo);
    }

    /**
     * 分页查询当前生效测试用例草稿 + 最近一次生成摘要。
     * 分页参数继承分页基类 PageQuery，由查询串绑定；不合法直接返回失败结果。
     *
     * @param versionId 文档版本 id
     * @param page     分页参数
     * @return 草稿分页结果
     */
    @GetMapping("/{versionId}/test-cases")
    public ServiceResult<TestCasePageVO> drafts(@PathVariable Long versionId, PageQuery page) {
        String check = page.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }
        TestCaseDraftPageBO bo = draftService.pageDrafts(versionId, page);
        TestCasePageVO vo = BeanUtilX.map(bo, TestCasePageVO::new,
                (s, t) -> t.setPage(toDraftPage(s.getPage())));
        return ServiceResult.success(vo);
    }

    /**
     * 人工审核阶段单条草稿编辑；编辑后草稿集指纹变化，当前评审报告即失效。
     *
     * @param versionId 文档版本 id
     * @param seq       用例序号
     * @param query     编辑入参
     * @return 编辑后的草稿
     */
    @PutMapping("/{versionId}/test-cases/{seq}")
    public ServiceResult<TestCaseDraftVO> updateDraft(@PathVariable Long versionId,
                                                      @PathVariable Integer seq,
                                                      @RequestBody TestCaseDraftUpdateQuery query) {
        if (query == null) {
            return ServiceResult.fail("参数错误，请求体不能为空");
        }
        String check = query.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }
        DraftUpdateParam param = BeanUtilX.map(query, DraftUpdateParam::new);
        return ServiceResult.success(BeanUtilX.map(
                draftService.updateDraft(versionId, seq, param), TestCaseDraftVO::new));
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
}
