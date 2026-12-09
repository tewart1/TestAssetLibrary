package com.asset.biz.service;

import com.asset.dao.entity.DocumentEntity;

import java.util.List;

/**
 * 逻辑文档服务接口：新建与查询契约。
 *
 * <p>落库时机（实现决策）：document 行在文件校验、判重全部通过之后、
 * TOS 上传之前插入——对象键含 document_id，必须先有 id 才能上传。
 * 后续步骤失败时由调用方触发补偿删除，避免留下空文档。
 */
public interface DocumentService {

    /**
     * 同名查重：(project_id, name, deleted = 0)，命中抛 BizException(DOCUMENT_NAME_DUPLICATED)。
     *
     * @param projectId 项目 id
     * @param name      逻辑文档名
     */
    void checkNameAvailable(Long projectId, String name);

    /**
     * 查重通过后创建逻辑文档，回填 id 供 TOS 对象键使用。
     *
     * @param projectId 项目 id
     * @param name      逻辑文档名
     * @return 已落库的文档实体（含 id）
     */
    DocumentEntity create(Long projectId, String name);

    /**
     * 取活文档；不存在或已删除抛 BizException(DOCUMENT_NOT_FOUND)。
     *
     * @param documentId 逻辑文档 id
     * @return 活文档实体
     */
    DocumentEntity getActiveOrThrow(Long documentId);

    /**
     * 查询项目内活文档列表（最新创建在前）；项目不存在时返回空列表。
     *
     * @param projectId 项目 id
     * @return 活文档列表
     */
    List<DocumentEntity> listByProject(Long projectId);

    /**
     * 统计项目内活文档数（deleted = 0）；供项目删除守卫等跨域调用方使用。
     *
     * @param projectId 项目 id
     * @return 活文档数
     */
    int countActiveByProjectId(Long projectId);

    /**
     * 软删除文档（deleted = 1）；版本与 TOS 原件保留。不存在或已删除抛 DOCUMENT_NOT_FOUND。
     *
     * @param documentId 逻辑文档 id
     */
    void delete(Long documentId);

    /**
     * 补偿删除：仅限本次请求刚创建、尚无任何版本的空文档。
     * 尽力而为——补偿自身失败只记日志，不掩盖原始异常。
     *
     * @param documentId 逻辑文档 id
     */
    void deleteEmptyDocument(Long documentId);
}
