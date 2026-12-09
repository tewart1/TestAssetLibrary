package com.asset.biz.service;

import com.asset.biz.common.BizException;
import com.asset.biz.service.DocumentService;
import com.asset.biz.service.impl.ProjectServiceImpl;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.ProjectEntity;
import com.asset.dao.mapper.ProjectMapper;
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
 * 项目服务：同名查重、删除守卫（有文档拒绝 / 无文档软删）。
 */
class ProjectServiceImplTest {

    private ProjectMapper projectMapper;
    private DocumentService documentService;
    private ProjectServiceImpl service;

    @BeforeEach
    void setUp() {
        projectMapper = mock(ProjectMapper.class);
        documentService = mock(DocumentService.class);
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
        service = new ProjectServiceImpl(projectMapper, documentService, currentUser);
    }

    private ProjectEntity project(Long id) {
        ProjectEntity entity = new ProjectEntity();
        entity.setId(id);
        entity.setName("登录模块");
        return entity;
    }

    @Test
    @DisplayName("同名项目 → PROJECT_NAME_DUPLICATED，不落库")
    void duplicateNameRejected() {
        when(projectMapper.selectActiveByOwnerIdAndName(1L, "登录模块")).thenReturn(project(99L));
        BizException e = assertThrows(BizException.class, () -> service.create("登录模块", null));
        assertEquals("PROJECT_NAME_DUPLICATED", e.getCode());
        verify(projectMapper, never()).insert(any());
    }

    @Test
    @DisplayName("项目内有活文档 → PROJECT_NOT_EMPTY，不执行软删")
    void deleteProjectWithDocumentsRejected() {
        when(projectMapper.selectActiveById(100L)).thenReturn(project(100L));
        when(documentService.countActiveByProjectId(100L)).thenReturn(2);
        BizException e = assertThrows(BizException.class, () -> service.delete(100L));
        assertEquals("PROJECT_NOT_EMPTY", e.getCode());
        verify(projectMapper, never()).softDeleteById(any(), any());
    }

    @Test
    @DisplayName("空项目软删成功，记录操作人")
    void deleteEmptyProjectSoftDeletes() {
        when(projectMapper.selectActiveById(100L)).thenReturn(project(100L));
        when(documentService.countActiveByProjectId(100L)).thenReturn(0);
        service.delete(100L);
        verify(projectMapper).softDeleteById(100L, 1L);
    }

    @Test
    @DisplayName("删除不存在的项目 → PROJECT_NOT_FOUND")
    void deleteMissingProjectRejected() {
        when(projectMapper.selectActiveById(404L)).thenReturn(null);
        BizException e = assertThrows(BizException.class, () -> service.delete(404L));
        assertEquals("PROJECT_NOT_FOUND", e.getCode());
    }
}
