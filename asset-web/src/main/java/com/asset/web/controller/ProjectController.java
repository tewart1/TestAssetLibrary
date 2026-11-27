package com.asset.web.controller;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.service.ProjectService;
import com.asset.dao.entity.ProjectEntity;
import com.asset.web.common.ServiceResult;
import com.asset.web.query.ProjectCreateQuery;
import com.asset.web.vo.ProjectVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 流程第 1 步的项目支撑：新建 / 选择已有项目。
 */
@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projectService;

    /** 构造注入：项目服务 */
    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    /** 新建项目（流程第 1 步的"新建"分支），同名即拒绝 */
    @PostMapping
    public ServiceResult<ProjectVO> create(@RequestBody ProjectCreateQuery query) {
        String error = query.checkQuery();
        if (error != null) {
            throw new BizException(ErrorCodes.PARAM_INVALID, error);
        }
        ProjectEntity entity = projectService.create(query.getName().trim(), query.getDescription());
        return ServiceResult.ok(toVO(entity));
    }

    /** 当前用户项目列表（流程第 1 步的"选择已有"分支） */
    @GetMapping
    public ServiceResult<List<ProjectVO>> listMine() {
        return ServiceResult.ok(projectService.listMine().stream().map(this::toVO).toList());
    }

    /** 软删除项目；项目内有活文档时由 Service 守卫拒绝 */
    @DeleteMapping("/{projectId}")
    public ServiceResult<Void> delete(@PathVariable Long projectId) {
        projectService.delete(projectId);
        return ServiceResult.ok(null);
    }

    /** Entity → VO：仅暴露展示字段，owner / deleted 等内部字段不出接口 */
    private ProjectVO toVO(ProjectEntity entity) {
        return ProjectVO.builder()
                .id(entity.getId())
                .name(entity.getName())
                .description(entity.getDescription())
                .createTime(entity.getCreateTime())
                .build();
    }
}
