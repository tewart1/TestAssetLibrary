package com.asset.biz.service.impl;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.service.DocumentService;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentEntity;
import com.asset.dao.mapper.DocumentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 逻辑文档服务实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentServiceImpl implements DocumentService {

    private final DocumentMapper documentMapper;
    private final CurrentUserProvider currentUser;

    /**
     * 同名查重：命中 idx_project_deleted 前缀，活记录同名即拒绝。
     *
     * @param projectId 项目 id
     * @param name      逻辑文档名
     */
    @Override
    public void checkNameAvailable(Long projectId, String name) {
        if (documentMapper.selectActiveByProjectIdAndName(projectId, name) != null) {
            throw new BizException(ErrorCodes.DOCUMENT_NAME_DUPLICATED,
                    "项目内已存在同名文档：" + name + "，如需更新请改为上传新版本");
        }
    }

    /**
     * 创建逻辑文档：创建前再查重一次，create_by 取当前用户。
     *
     * @param projectId 项目 id
     * @param name      逻辑文档名
     * @return 已落库的文档实体
     */
    @Override
    public DocumentEntity create(Long projectId, String name) {
        checkNameAvailable(projectId, name);

        DocumentEntity entity = new DocumentEntity();
        entity.setProjectId(projectId);
        entity.setName(name);
        entity.setCreateBy(currentUser.getUserId());
        documentMapper.insert(entity);
        log.info("创建逻辑文档成功 projectId={} documentId={} name={}", projectId, entity.getId(), name);
        return entity;
    }

    /**
     * 取活文档：仅查活记录（deleted = 0），查不到即业务异常。
     *
     * @param documentId 逻辑文档 id
     * @return 活文档实体
     */
    @Override
    public DocumentEntity getActiveOrThrow(Long documentId) {
        DocumentEntity document = documentMapper.selectActiveById(documentId);
        if (document == null) {
            log.info("查询活文档：文档不存在或已删除 documentId={}", documentId);
            throw new BizException(ErrorCodes.DOCUMENT_NOT_FOUND, "文档不存在或已删除：" + documentId);
        }
        return document;
    }

    /**
     * 按项目查活文档，命中 idx_project_deleted。
     *
     * @param projectId 项目 id
     * @return 活文档列表
     */
    @Override
    public List<DocumentEntity> listByProject(Long projectId) {
        return documentMapper.selectActiveByProjectId(projectId);
    }

    /**
     * 按项目统计活文档数，命中 idx_project_deleted。
     *
     * @param projectId 项目 id
     * @return 活文档数
     */
    @Override
    public int countActiveByProjectId(Long projectId) {
        return documentMapper.countActiveByProjectId(projectId);
    }

    /**
     * 软删除文档；不做级联，版本是不可变资产，随文档隐藏而非删除。
     *
     * @param documentId 逻辑文档 id
     */
    @Override
    public void delete(Long documentId) {
        getActiveOrThrow(documentId);
        documentMapper.softDeleteById(documentId, currentUser.getUserId());
        log.info("软删除文档成功 documentId={}", documentId);
    }

    /**
     * 物理删除空文档；失败仅记日志，调用方的原始异常继续传播。
     *
     * @param documentId 逻辑文档 id
     */
    @Override
    public void deleteEmptyDocument(Long documentId) {
        try {
            documentMapper.deleteById(documentId);
        } catch (RuntimeException e) {
            log.error("补偿删除空文档失败，documentId={}，需人工清理", documentId, e);
        }
    }
}
