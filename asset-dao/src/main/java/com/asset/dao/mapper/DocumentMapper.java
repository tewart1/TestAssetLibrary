package com.asset.dao.mapper;

import com.asset.dao.entity.DocumentEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * document 持久层接口。1.1 范围内的动作：插入、按 id / 同名查重、补偿删除。
 */
@Mapper
public interface DocumentMapper {

    /** 插入并回填自增主键。TOS 对象键含 document_id，故必须先于对象上传落库 */
    int insert(DocumentEntity entity);

    /** 仅查活记录（deleted = 0），未命中返回 null */
    DocumentEntity selectActiveById(@Param("id") Long id);

    /** 应用层同名查重：(project_id, name, deleted = 0)，命中 idx_project_deleted 前缀 */
    DocumentEntity selectActiveByProjectIdAndName(@Param("projectId") Long projectId,
                                                  @Param("name") String name);

    /** 项目内活文档列表（前端"上传新版本"时选择文档用），命中 idx_project_deleted */
    List<DocumentEntity> selectActiveByProjectId(@Param("projectId") Long projectId);

    /** 项目内活文档计数（项目删除守卫用） */
    int countActiveByProjectId(@Param("projectId") Long projectId);

    /** 软删除：deleted = 1 并记录操作人；版本与 TOS 原件保留（不可变资产） */
    int softDeleteById(@Param("id") Long id, @Param("updateBy") Long updateBy);

    /**
     * 物理删除。仅供补偿场景使用：本次请求刚创建、尚无任何版本的空文档，
     * 在后续步骤失败时回滚删除。禁止用于正常业务删除（那应是软删）。
     */
    int deleteById(@Param("id") Long id);
}
