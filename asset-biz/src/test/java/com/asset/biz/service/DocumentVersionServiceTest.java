package com.asset.biz.service;

import com.asset.biz.bo.UploadResultBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.config.UploadProperties;
import com.asset.biz.param.DocumentUploadParam;
import com.asset.biz.param.UploadIntent;
import com.asset.biz.parser.DocxParser;
import com.asset.biz.parser.MdParser;
import com.asset.biz.parser.TxtParser;
import com.asset.biz.service.impl.DocumentVersionServiceImpl;
import com.asset.biz.tos.TosUtil;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.biz.validator.FileValidator;
import com.asset.dao.entity.DocumentEntity;
import com.asset.dao.entity.DocumentVersionEntity;
import com.asset.dao.entity.ProjectEntity;
import com.asset.dao.mapper.DocumentVersionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DuplicateKeyException;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 十步编排的业务正确性：判重命中不落库不写 TOS、版本号分配、
 * 先 OSS 后 DB 的顺序、失败补偿、跨文档相同拒绝。
 * DB 与 TOS 用 Mockito 隔离；校验 / 解析 / 规范化 / 哈希走真实实现。
 */
class DocumentVersionServiceTest {

    private static final Long PROJECT_ID = 100L;
    private static final Long DOCUMENT_ID = 10L;
    private static final byte[] CONTENT = "# 登录模块\n\n密码必填\n".getBytes(StandardCharsets.UTF_8);

    private ProjectService projectService;
    private DocumentService documentService;
    private DocumentVersionMapper versionMapper;
    private TosUtil tosUtil;
    private DocumentVersionService service;

    @BeforeEach
    void setUp() {
        projectService = mock(ProjectService.class);
        documentService = mock(DocumentService.class);
        versionMapper = mock(DocumentVersionMapper.class);
        tosUtil = mock(TosUtil.class);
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
        service = new DocumentVersionServiceImpl(projectService, documentService, versionMapper,
                new FileValidator(new UploadProperties()),
                List.of(new MdParser(), new TxtParser(), new DocxParser()),
                tosUtil, currentUser);

        ProjectEntity project = new ProjectEntity();
        project.setId(PROJECT_ID);
        when(projectService.getActiveOrThrow(PROJECT_ID)).thenReturn(project);
    }

    private DocumentEntity document(Long id, Long projectId, String name) {
        DocumentEntity document = new DocumentEntity();
        document.setId(id);
        document.setProjectId(projectId);
        document.setName(name);
        return document;
    }

    private DocumentUploadParam newDocumentParam() {
        DocumentUploadParam param = new DocumentUploadParam();
        param.setProjectId(PROJECT_ID);
        param.setIntent(UploadIntent.NEW_DOCUMENT);
        param.setDocumentName("登录模块 PRD");
        param.setOriginalFilename("登录.md");
        param.setContent(CONTENT);
        return param;
    }

    private DocumentUploadParam newVersionParam() {
        DocumentUploadParam param = newDocumentParam();
        param.setIntent(UploadIntent.NEW_VERSION);
        param.setDocumentId(DOCUMENT_ID);
        param.setDocumentName(null);
        when(documentService.getActiveOrThrow(DOCUMENT_ID))
                .thenReturn(document(DOCUMENT_ID, PROJECT_ID, "登录模块 PRD"));
        return param;
    }

    private void stubCreateDocument() {
        when(documentService.create(PROJECT_ID, "登录模块 PRD"))
                .thenReturn(document(DOCUMENT_ID, PROJECT_ID, "登录模块 PRD"));
    }

    private void stubInsertAssignsId(long id) {
        when(versionMapper.insert(any(DocumentVersionEntity.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, DocumentVersionEntity.class).setId(id);
            return 1;
        });
    }

    private DocumentVersionEntity existingVersion(long id, int versionNo) {
        DocumentVersionEntity entity = new DocumentVersionEntity();
        entity.setId(id);
        entity.setDocumentId(DOCUMENT_ID);
        entity.setVersionNo(versionNo);
        return entity;
    }

    @Test
    @DisplayName("新建文档：先落 document 行再上传 TOS，versionNo=1，键为 project/document/version")
    void newDocumentHappyPath() {
        stubCreateDocument();
        when(versionMapper.selectMaxVersionNo(DOCUMENT_ID)).thenReturn(null);
        stubInsertAssignsId(500L);

        UploadResultBO result = service.upload(newDocumentParam());

        assertEquals(500L, result.getVersionId());
        assertEquals(1, result.getVersionNo());
        assertFalse(result.isDeduplicated());
        assertNull(result.getNotice());
        InOrder order = inOrder(documentService, tosUtil, versionMapper);
        order.verify(documentService).create(PROJECT_ID, "登录模块 PRD");
        order.verify(tosUtil).putBytes("100/10/1", CONTENT);
        order.verify(versionMapper).insert(any(DocumentVersionEntity.class));
    }

    @Test
    @DisplayName("同名文档：入口拒绝，不写 TOS 不落版本")
    void duplicateNameRejected() {
        org.mockito.Mockito.doThrow(new BizException(ErrorCodes.DOCUMENT_NAME_DUPLICATED, "同名"))
                .when(documentService).checkNameAvailable(PROJECT_ID, "登录模块 PRD");

        BizException e = assertThrows(BizException.class, () -> service.upload(newDocumentParam()));
        assertEquals("DOCUMENT_NAME_DUPLICATED", e.getCode());
        verifyNoInteractions(tosUtil);
        verify(versionMapper, never()).insert(any());
    }

    @Test
    @DisplayName("raw 命中：第 5 步终止，返回既有版本，不查 normalized、不写 TOS、不落库")
    void rawHitIsIdempotent() {
        DocumentUploadParam param = newVersionParam();
        when(versionMapper.selectByRawSha256(eq(DOCUMENT_ID), anyString()))
                .thenReturn(existingVersion(500L, 2));

        UploadResultBO result = service.upload(param);

        assertTrue(result.isDeduplicated());
        assertEquals("IDENTICAL_FILE", result.getReason());
        assertEquals(500L, result.getVersionId());
        assertEquals(2, result.getVersionNo());
        verify(versionMapper, never()).selectByNormalizedSha256(any(), any());
        verify(versionMapper, never()).insert(any());
        verifyNoInteractions(tosUtil);
    }

    @Test
    @DisplayName("normalized 命中：raw 不同但正文相同 → CONTENT_UNCHANGED，不占版本号")
    void normalizedHitIsIdempotent() {
        DocumentUploadParam param = newVersionParam();
        when(versionMapper.selectByRawSha256(eq(DOCUMENT_ID), anyString())).thenReturn(null);
        when(versionMapper.selectByNormalizedSha256(eq(DOCUMENT_ID), anyString()))
                .thenReturn(existingVersion(600L, 3));

        UploadResultBO result = service.upload(param);

        assertTrue(result.isDeduplicated());
        assertEquals("CONTENT_UNCHANGED", result.getReason());
        assertEquals(600L, result.getVersionId());
        verify(versionMapper, never()).insert(any());
        verifyNoInteractions(tosUtil);
    }

    @Test
    @DisplayName("已有文档新内容：versionNo = MAX + 1，TOS 键随之递增")
    void newVersionBumpsMax() {
        DocumentUploadParam param = newVersionParam();
        when(versionMapper.selectByRawSha256(eq(DOCUMENT_ID), anyString())).thenReturn(null);
        when(versionMapper.selectByNormalizedSha256(eq(DOCUMENT_ID), anyString())).thenReturn(null);
        when(versionMapper.selectMaxVersionNo(DOCUMENT_ID)).thenReturn(3);
        stubInsertAssignsId(700L);

        UploadResultBO result = service.upload(param);

        assertEquals(4, result.getVersionNo());
        verify(tosUtil).putBytes("100/10/4", CONTENT);
        verify(documentService, never()).create(any(), any());
    }

    @Test
    @DisplayName("TOS 上传失败：补偿删除本次创建的空文档，异常原样抛出")
    void tosFailureCompensatesNewDocument() {
        stubCreateDocument();
        when(versionMapper.selectMaxVersionNo(DOCUMENT_ID)).thenReturn(null);
        org.mockito.Mockito.doThrow(new BizException(ErrorCodes.TOS_UPLOAD_FAILED, "网络失败"))
                .when(tosUtil).putBytes(anyString(), any());

        BizException e = assertThrows(BizException.class, () -> service.upload(newDocumentParam()));
        assertEquals("TOS_UPLOAD_FAILED", e.getCode());
        verify(documentService).deleteEmptyDocument(DOCUMENT_ID);
        verify(versionMapper, never()).insert(any());
    }

    @Test
    @DisplayName("跨文档内容相同：拒绝新建，零落库、零 TOS 副作用")
    void crossDocumentDuplicateRejected() {
        DocumentVersionEntity cross = existingVersion(800L, 1);
        cross.setDocumentId(20L);
        when(versionMapper.selectByProjectIdAndNormalizedSha256(eq(PROJECT_ID), anyString()))
                .thenReturn(cross);
        when(documentService.getActiveOrThrow(20L)).thenReturn(document(20L, PROJECT_ID, "支付模块 PRD"));

        BizException e = assertThrows(BizException.class, () -> service.upload(newDocumentParam()));
        assertEquals("DOCUMENT_CONTENT_DUPLICATED", e.getCode());
        assertTrue(e.getMessage().contains("支付模块 PRD"));
        verify(documentService, never()).create(any(), any());
        verify(versionMapper, never()).insert(any());
        verifyNoInteractions(tosUtil);
    }

    @Test
    @DisplayName("文档不属于所选项目 → PARAM_INVALID")
    void documentInOtherProjectRejected() {
        DocumentUploadParam param = newDocumentParam();
        param.setIntent(UploadIntent.NEW_VERSION);
        param.setDocumentId(DOCUMENT_ID);
        when(documentService.getActiveOrThrow(DOCUMENT_ID))
                .thenReturn(document(DOCUMENT_ID, 999L, "别的文档"));

        BizException e = assertThrows(BizException.class, () -> service.upload(param));
        assertEquals("PARAM_INVALID", e.getCode());
        verifyNoInteractions(tosUtil);
    }

    @Test
    @DisplayName("唯一键冲突 → VERSION_CONFLICT；已有文档不做补偿删除")
    void uniqueKeyConflictSurfacesAsBizError() {
        DocumentUploadParam param = newVersionParam();
        when(versionMapper.selectByRawSha256(eq(DOCUMENT_ID), anyString())).thenReturn(null);
        when(versionMapper.selectByNormalizedSha256(eq(DOCUMENT_ID), anyString())).thenReturn(null);
        when(versionMapper.selectMaxVersionNo(DOCUMENT_ID)).thenReturn(1);
        when(versionMapper.insert(any())).thenThrow(new DuplicateKeyException("uk_doc_version"));

        BizException e = assertThrows(BizException.class, () -> service.upload(param));
        assertEquals("VERSION_CONFLICT", e.getCode());
        verify(documentService, never()).deleteEmptyDocument(any());
    }
}
