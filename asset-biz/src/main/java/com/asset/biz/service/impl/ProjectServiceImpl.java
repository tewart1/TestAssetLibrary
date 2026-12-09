package com.asset.biz.service.impl;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.service.DocumentService;
import com.asset.biz.service.ProjectService;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.ProjectEntity;
import com.asset.dao.mapper.ProjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 项目服务实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectServiceImpl implements ProjectService {

    private final ProjectMapper projectMapper;
    private final DocumentService documentService;
    private final CurrentUserProvider currentUser;

    /**
     * 新建项目：先查重后插入；并发同名窗口已知接受（单人场景）。
     *
     * @param name        项目名
     * @param description 项目描述
     * @return 已落库的项目实体
     */
    @Override
    public ProjectEntity create(String name, String description) {
        Long userId = currentUser.getUserId();
        if (projectMapper.selectActiveByOwnerIdAndName(userId, name) != null) {
            throw new BizException(ErrorCodes.PROJECT_NAME_DUPLICATED, "已存在同名项目：" + name);
        }

        ProjectEntity entity = new ProjectEntity();
        entity.setName(name);
        entity.setDescription(description);
        entity.setOwnerId(userId);
        entity.setCreateBy(userId);
        projectMapper.insert(entity);
        log.info("创建项目成功 projectId={} name={}", entity.getId(), name);
        return entity;
    }

    /**
     * 按归属人查活记录，命中 idx_owner_deleted。
     *
     * @return 活项目列表
     */
    @Override
    public List<ProjectEntity> listMine() {
        return projectMapper.selectActiveByOwnerId(currentUser.getUserId());
    }

    /**
     * 取活项目：仅查活记录（deleted = 0），查不到即业务异常。
     *
     * @param projectId 项目 id
     * @return 活项目实体
     */
    @Override
    public ProjectEntity getActiveOrThrow(Long projectId) {
        ProjectEntity project = projectMapper.selectActiveById(projectId);
        if (project == null) {
            log.info("查询活项目：项目不存在或已删除 projectId={}", projectId);
            throw new BizException(ErrorCodes.PROJECT_NOT_FOUND, "项目不存在或已删除：" + projectId);
        }
        return project;
    }

    /**
     * 删除项目：守卫为一次 count 查询；有活文档即拒绝，提示先处理文档。
     *
     * @param projectId 项目 id
     */
    @Override
    public void delete(Long projectId) {
        getActiveOrThrow(projectId);
        if (documentService.countActiveByProjectId(projectId) > 0) {
            throw new BizException(ErrorCodes.PROJECT_NOT_EMPTY, "项目内仍有文档，请先删除文档后再删除项目");
        }
        projectMapper.softDeleteById(projectId, currentUser.getUserId());
        log.info("软删除项目成功 projectId={}", projectId);
    }
}
