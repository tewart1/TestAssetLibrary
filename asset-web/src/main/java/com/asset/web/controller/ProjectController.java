package com.asset.web.controller;

import com.asset.biz.common.BeanUtilX;
import com.asset.biz.service.ProjectService;
import com.asset.dao.entity.ProjectEntity;
import com.asset.web.common.ServiceResult;
import com.asset.web.query.ProjectCreateQuery;
import com.asset.web.vo.ProjectVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 流程第 1 步的项目支撑：新建 / 选择已有项目。
 */
@Slf4j
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    /**
     * 新建项目（流程第 1 步的"新建"分支），同名即拒绝。
     *
     * @param query 新建入参
     * @return 新建后的项目
     */
    @PostMapping
    public ServiceResult<ProjectVO> create(@RequestBody ProjectCreateQuery query) {
        String check = query.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }
        ProjectEntity entity = projectService.create(query.getName().trim(), query.getDescription());
        return ServiceResult.success(BeanUtilX.map(entity, ProjectVO::new));
    }

    /**
     * 当前用户项目列表（流程第 1 步的"选择已有"分支）。
     *
     * @return 项目列表
     */
    @GetMapping
    public ServiceResult<List<ProjectVO>> listMine() {
        List<ProjectVO> projects = BeanUtilX.mapList(projectService.listMine(), ProjectVO::new);
        return ServiceResult.success(projects);
    }

    /**
     * 软删除项目；项目内有活文档时由 Service 守卫拒绝。
     *
     * @param projectId 项目 id
     * @return 空结果
     */
    @DeleteMapping("/{projectId}")
    public ServiceResult<Void> delete(@PathVariable Long projectId) {
        projectService.delete(projectId);
        return ServiceResult.success(null);
    }
}
