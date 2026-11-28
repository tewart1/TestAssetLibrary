package com.asset.dao.mapper;

import com.asset.dao.entity.DocumentVersionEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * document_version 持久层接口，对应 PRD 1.1.1 的四个数据库动作。
 *
 * <p>版本是不可变资产（只增不改），故有意不提供 update / delete 方法。
 * 两条判重查询分别命中 uk_doc_raw / uk_doc_norm，等值条件顺序与索引列一致。
 */
@Mapper
public interface DocumentVersionMapper {

    /**
     * 第 9 步落库。XML 中配置 useGeneratedKeys 回填自增主键，
     * 第 10 步返回的 version_id 即 entity.getId()。
     */
    int insert(DocumentVersionEntity entity);

    /** 第 5 步：命中 uk_doc_raw (document_id, raw_sha256)，未命中返回 null */
    DocumentVersionEntity selectByRawSha256(@Param("documentId") Long documentId,
                                            @Param("rawSha256") String rawSha256);

    /** 第 7 步：命中 uk_doc_norm (document_id, normalized_text_sha256)，未命中返回 null */
    DocumentVersionEntity selectByNormalizedSha256(@Param("documentId") Long documentId,
                                                   @Param("normalizedTextSha256") String normalizedTextSha256);

    /** 第 8 步：MAX(version_no)，空文档返回 null，应用层 COALESCE 后 +1。不做并发控制（已知接受） */
    Integer selectMaxVersionNo(@Param("documentId") Long documentId);

    /** 按主键查询，1.2 提取编排入口使用；不存在返回 null */
    DocumentVersionEntity selectById(@Param("id") Long id);

    /** 版本列表，按 version_no 倒序（最新版本在前） */
    List<DocumentVersionEntity> selectByDocumentId(@Param("documentId") Long documentId);

    /**
     * 新建文档时第 7 步的退化形态：项目内跨文档 normalized 相同探测。
     * JOIN document 过滤 project_id 与 deleted = 0，命中仅用于提示，不阻断。
     */
    DocumentVersionEntity selectByProjectIdAndNormalizedSha256(@Param("projectId") Long projectId,
                                                               @Param("normalizedTextSha256") String normalizedTextSha256);
}
