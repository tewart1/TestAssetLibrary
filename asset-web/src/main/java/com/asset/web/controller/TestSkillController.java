package com.asset.web.controller;

import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.param.TestSkillSaveParam;
import com.asset.biz.service.TestSkillService;
import com.asset.web.common.ServiceResult;
import com.asset.web.query.TestSkillSaveQuery;
import com.asset.web.vo.TestSkillVO;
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

import java.util.List;

/**
 * 测试规范 skill 入口。纯提示词模式：列表供生成时选择，创建 / 编辑 / 停用维护自定义提示词。
 */
@Slf4j
@RestController
@RequestMapping("/api/test-skills")
@RequiredArgsConstructor
public class TestSkillController {

    private final TestSkillService testSkillService;

    /**
     * 查询当前 active 测试规范列表。
     *
     * @return 测试规范列表
     */
    @GetMapping("/active")
    public ServiceResult<List<TestSkillVO>> active() {
        List<TestSkillVO> skills = testSkillService.listActive().stream().map(this::toVO).toList();
        return ServiceResult.success(skills);
    }

    /**
     * 查询规范详情（含 prompt，供编辑回填）；不限 active，历史版本也可查看。
     *
     * @param id 测试规范 id
     * @return 测试规范详情
     */
    @GetMapping("/{id}")
    public ServiceResult<TestSkillVO> detail(@PathVariable Long id) {
        return ServiceResult.success(toVO(testSkillService.getDetail(id)));
    }

    /**
     * 创建测试规范；名称重名即拒绝。
     *
     * @param query 保存入参
     * @return 创建后的测试规范
     */
    @PostMapping
    public ServiceResult<TestSkillVO> create(@RequestBody TestSkillSaveQuery query) {
        String check = query.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }
        TestSkillSaveParam param = BeanUtilX.map(query, TestSkillSaveParam::new);
        return ServiceResult.success(toVO(testSkillService.create(param)));
    }

    /**
     * 编辑测试规范：产生新版本，旧版本行退出 latest。
     *
     * @param id    测试规范 id
     * @param query 保存入参
     * @return 编辑后的测试规范
     */
    @PutMapping("/{id}")
    public ServiceResult<TestSkillVO> update(@PathVariable Long id, @RequestBody TestSkillSaveQuery query) {
        String check = query.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }
        TestSkillSaveParam param = BeanUtilX.map(query, TestSkillSaveParam::new);
        return ServiceResult.success(toVO(testSkillService.update(id, param)));
    }

    /**
     * 停用测试规范；停用后不再出现在 active 列表。
     *
     * @param id 测试规范 id
     * @return 空结果
     */
    @PostMapping("/{id}/disable")
    public ServiceResult<Void> disable(@PathVariable Long id) {
        testSkillService.disable(id);
        return ServiceResult.success(null);
    }

    /**
     * BO → VO：同名字段拷贝，prompt 从 content 中取出供编辑回填。
     *
     * @param bo 测试规范 BO
     * @return 测试规范 VO
     */
    private TestSkillVO toVO(TestSkillBO bo) {
        return BeanUtilX.map(bo, TestSkillVO::new, (s, t) -> {
            if (s.getContent() != null) {
                t.setPrompt(s.getContent().getPrompt());
            }
        });
    }
}
