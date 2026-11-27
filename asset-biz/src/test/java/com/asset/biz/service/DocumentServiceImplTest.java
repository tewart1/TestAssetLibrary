package com.asset.biz.service;

import com.asset.biz.common.BizException;
import com.asset.biz.service.impl.DocumentServiceImpl;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentEntity;
import com.asset.dao.mapper.DocumentMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 文档服务：软删除只改 deleted 标记，不做级联。
 */
class DocumentServiceImplTest {

    private DocumentMapper documentMapper;
    private DocumentServiceImpl service;

    @BeforeEach
    void setUp() {
        documentMapper = mock(DocumentMapper.class);
        CurrentUserProvider currentUser = new CurrentUserProvider() {
            @Override
            public Long getUserId() {
                return 1L;
            }

            @Override
            public String getUserName() {
                return "jason";
            }
        };
        service = new DocumentServiceImpl(documentMapper, currentUser);
    }

    private DocumentEntity document(Long id) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(id);
        entity.setProjectId(100L);
        entity.setName("登录模块 PRD");
        return entity;
    }

    @Test
    @DisplayName("软删除活文档：deleted = 1 并记录操作人")
    void deleteActiveSoftDeletes() {
        when(documentMapper.selectActiveById(10L)).thenReturn(document(10L));
        service.delete(10L);
        verify(documentMapper).softDeleteById(10L, 1L);
    }

    @Test
    @DisplayName("删除不存在 / 已删除文档 → DOCUMENT_NOT_FOUND，不执行更新")
    void deleteMissingRejected() {
        when(documentMapper.selectActiveById(404L)).thenReturn(null);
        BizException e = assertThrows(BizException.class, () -> service.delete(404L));
        assertEquals("DOCUMENT_NOT_FOUND", e.getCode());
        verify(documentMapper, never()).softDeleteById(any(), any());
    }
}
