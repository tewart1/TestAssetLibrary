package com.asset.dao.mapper;

import com.asset.dao.entity.ProjectEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * project 持久层接口。1.1 只需新建与选择项目，故仅插入与查询。
 */
@Mapper
public interface ProjectMapper {

    /** 插入并回填自增主键；owner_id / create_by 由 Service 以当前用户填充 */
    int insert(ProjectEntity entity);

    /** 仅查活记录，未命中返回 null */
    ProjectEntity selectActiveById(@Param("id") Long id);

    /** 应用层同名查重：同一归属人下项目名唯一 */
    ProjectEntity selectActiveByOwnerIdAndName(@Param("ownerId") Long ownerId,
                                               @Param("name") String name);

    /** 当前用户的项目列表，命中 idx_owner_deleted */
    List<ProjectEntity> selectActiveByOwnerId(@Param("ownerId") Long ownerId);

    /** 软删除：deleted = 1 并记录操作人；调用方须先通过"项目内无活文档"守卫 */
    int softDeleteById(@Param("id") Long id, @Param("updateBy") Long updateBy);
}
