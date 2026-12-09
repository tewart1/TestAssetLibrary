package com.asset.biz.service;

import com.asset.dao.entity.ProjectEntity;

import java.util.List;

/**
 * 项目服务接口：新建与查询契约。
 * 同名唯一性由应用层查重保证（单人场景不做并发控制，已知接受）。
 */
public interface ProjectService {

    /**
     * 新建项目：同一归属人下同名查重，owner / create_by 取当前用户，回填 id。
     * 同名抛 BizException(PROJECT_NAME_DUPLICATED)。
     *
     * @param name        项目名
     * @param description 项目描述
     * @return 已落库的项目实体（含 id）
     */
    ProjectEntity create(String name, String description);

    /**
     * 查询当前用户的活项目列表（单用户阶段即全部项目）。
     *
     * @return 活项目列表
     */
    List<ProjectEntity> listMine();

    /**
     * 取活项目；不存在或已删除抛 BizException(PROJECT_NOT_FOUND)。
     *
     * @param projectId 项目 id
     * @return 活项目实体
     */
    ProjectEntity getActiveOrThrow(Long projectId);

    /**
     * 软删除项目。守卫：项目内仍有活文档时抛 BizException(PROJECT_NOT_EMPTY)，
     * 不允许级联软删（误删代价过大），也不允许产生孤儿文档。
     *
     * @param projectId 项目 id
     */
    void delete(Long projectId);
}
