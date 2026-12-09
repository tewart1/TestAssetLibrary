package com.asset.biz.service.impl;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.service.DocumentService;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentEntity;
import com.asset.dao.mapper.DocumentMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 逻辑文档服务实现。当前唯一实现；接口与实现分离沿用参考项目约定。
 */
@Service
public class DocumentServiceImpl implements DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentServiceImpl.class);

    private final DocumentMapper documentMapper;
    private final CurrentUserProvider currentUser;

    /** 构造注入：文档持久层 + 当前用户来源 */
    public DocumentServiceImpl(DocumentMapper documentMapper, CurrentUserProvider currentUser) {
        this.documentMapper = documentMapper;
        this.currentUser = currentUser;
    }

    /** 命中 idx_project_deleted 前缀，活记录同名即拒绝 */
    @Override
    public void checkNameAvailable(Long projectId, String name) {
        if (documentMapper.selectActiveByProjectIdAndName(projectId, name) != null) {
            throw new BizException(ErrorCodes.DOCUMENT_NAME_DUPLICATED,
                    "项目内已存在同名文档：" + name + "，如需更新请改为上传新版本");
        }
    }

    /** 创建前再查重一次，create_by 取当前用户 */
    @Override
    public DocumentEntity create(Long projectId, String name) {
        checkNameAvailable(projectId, name);
        DocumentEntity entity = new DocumentEntity();
        entity.setProjectId(projectId);
        entity.setName(name);
        entity.setCreateBy(currentUser.getUserId());
        documentMapper.insert(entity);
        return entity;
    }

    /** 仅查活记录（deleted = 0），查不到即业务异常 */
    @Override
    public DocumentEntity getActiveOrThrow(Long documentId) {
        DocumentEntity document = documentMapper.selectActiveById(documentId);
        if (document == null) {
            throw new BizException(ErrorCodes.DOCUMENT_NOT_FOUND, "文档不存在或已删除：" + documentId);
        }
        return document;
    }

    /** 按项目查活文档，命中 idx_project_deleted */
    @Override
    public List<DocumentEntity> listByProject(Long projectId) {
        return documentMapper.selectActiveByProjectId(projectId);
    }


    /** 按项目统计活文档数，命中 idx_project_deleted */
    @Override
    public int countActiveByProjectId(Long projectId) {
        return documentMapper.countActiveByProjectId(projectId);
    }

    /** 软删除；不做级联，版本是不可变资产，随文档隐藏而非删除 */
    @Override
    public void delete(Long documentId) {
        getActiveOrThrow(documentId);
        documentMapper.softDeleteById(documentId, currentUser.getUserId());
    }

    /** 物理删除空文档；失败仅记日志，调用方的原始异常继续传播 */
    @Override
    public void deleteEmptyDocument(Long documentId) {
        try {
            documentMapper.deleteById(documentId);
        } catch (RuntimeException e) {
            log.error("补偿删除空文档失败，documentId={}，需人工清理", documentId, e);
        }
    }
}
