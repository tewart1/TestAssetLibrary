package com.asset.web.controller;

import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.param.TestSkillSaveParam;
import com.asset.biz.service.TestSkillService;
import com.asset.web.common.ServiceResult;
import com.asset.web.query.TestSkillSaveQuery;
import com.asset.web.vo.TestSkillVO;
import lombok.RequiredArgsConstructor;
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
@RestController
@RequestMapping("/api/test-skills")
@RequiredArgsConstructor
public class TestSkillController {

    private final TestSkillService testSkillService;

    /** 查询当前 active 测试规范列表 */
    @GetMapping("/active")
    public ServiceResult<List<TestSkillVO>> active() {
        return ServiceResult.ok(testSkillService.listActive().stream().map(this::toVO).toList());
    }

    /** 查询规范详情（含 prompt，供编辑回填）；不限 active，历史版本也可查看 */
    @GetMapping("/{id}")
    public ServiceResult<TestSkillVO> detail(@PathVariable Long id) {
        return ServiceResult.ok(toVO(testSkillService.getDetail(id)));
    }

    /** 创建测试规范；名称重名即拒绝 */
    @PostMapping
    public ServiceResult<TestSkillVO> create(@RequestBody TestSkillSaveQuery query) {
        String error = query.checkQuery();
        if (error != null) {
            throw new BizException(ErrorCodes.PARAM_INVALID, error);
        }
        return ServiceResult.ok(toVO(testSkillService.create(toParam(query))));
    }

    /** 编辑测试规范：产生新版本，旧版本行退出 latest */
    @PutMapping("/{id}")
    public ServiceResult<TestSkillVO> update(@PathVariable Long id, @RequestBody TestSkillSaveQuery query) {
        String error = query.checkQuery();
        if (error != null) {
            throw new BizException(ErrorCodes.PARAM_INVALID, error);
        }
        return ServiceResult.ok(toVO(testSkillService.update(id, toParam(query))));
    }

    /** 停用测试规范；停用后不再出现在 active 列表 */
    @PostMapping("/{id}/disable")
    public ServiceResult<Void> disable(@PathVariable Long id) {
        testSkillService.disable(id);
        return ServiceResult.ok(null);
    }

    /** Query → Param：web 层入参转业务层入参 */
    private TestSkillSaveParam toParam(TestSkillSaveQuery query) {
        TestSkillSaveParam param = new TestSkillSaveParam();
        param.setName(query.getName());
        param.setDescription(query.getDescription());
        param.setPrompt(query.getPrompt());
        return param;
    }

    /** BO → VO：prompt 一并返回供编辑回填，其余内部字段不出接口 */
    private TestSkillVO toVO(TestSkillBO bo) {
        return TestSkillVO.builder()
                .id(bo.getId())
                .name(bo.getName())
                .description(bo.getDescription())
                .status(bo.getStatus())
                .versionNo(bo.getVersionNo())
                .createTime(bo.getCreateTime())
                .prompt(bo.getContent() == null ? null : bo.getContent().getPrompt())
                .build();
    }
}
