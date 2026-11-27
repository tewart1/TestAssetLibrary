package com.asset.web.controller;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.bo.UploadResultBO;
import com.asset.biz.param.DocumentUploadParam;
import com.asset.biz.param.UploadIntent;
import com.asset.biz.service.DocumentService;
import com.asset.biz.service.DocumentVersionService;
import com.asset.web.common.ServiceResult;
import com.asset.web.query.DocumentUploadQuery;
import com.asset.web.vo.DocumentVO;
import com.asset.web.vo.DocumentVersionVO;
import com.asset.web.vo.UploadResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * 1.1 文档接入入口。校验失败统一抛 BizException，由全局异常处理收口。
 */
@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentVersionService documentVersionService;
    private final DocumentService documentService;

    /** 项目内文档列表，供前端"为已有文档上传新版本"选择文档 */
    @GetMapping
    public ServiceResult<List<DocumentVO>> listByProject(@RequestParam Long projectId) {
        List<DocumentVO> documents = documentService.listByProject(projectId).stream()
                .map(entity -> DocumentVO.builder()
                        .id(entity.getId())
                        .name(entity.getName())
                        .createTime(entity.getCreateTime())
                        .build())
                .toList();
        return ServiceResult.ok(documents);
    }

    /** 软删除文档；版本与原件保留，列表不再可见 */
    @DeleteMapping("/{documentId}")
    public ServiceResult<Void> delete(@PathVariable Long documentId) {
        documentService.delete(documentId);
        return ServiceResult.ok(null);
    }

    /**
     * 上传入口（multipart）：checkQuery → Param → 十步编排 → VO。
     * 校验失败抛 BizException 由全局异常收口；文件读取 IOException 走未预期异常分支。
     */
    @PostMapping("/upload")
    public ServiceResult<UploadResultVO> upload(@RequestParam("file") MultipartFile file,
                                                @ModelAttribute DocumentUploadQuery query) throws IOException {
        String error = query.checkQuery();
        if (error != null) {
            throw new BizException(ErrorCodes.PARAM_INVALID, error);
        }
        if (file.isEmpty()) {
            throw new BizException(ErrorCodes.FILE_EMPTY, "上传文件为空");
        }

        DocumentUploadParam param = new DocumentUploadParam();
        param.setProjectId(query.getProjectId());
        param.setIntent(UploadIntent.valueOf(query.getIntent()));
        param.setDocumentId(query.getDocumentId());
        param.setDocumentName(query.getDocumentName() == null ? null : query.getDocumentName().trim());
        param.setSource(query.getSource());
        param.setOriginalFilename(file.getOriginalFilename());
        param.setContent(file.getBytes());

        UploadResultBO bo = documentVersionService.upload(param);
        return ServiceResult.ok(UploadResultVO.builder()
                .versionId(bo.getVersionId())
                .documentId(bo.getDocumentId())
                .versionNo(bo.getVersionNo())
                .deduplicated(bo.isDeduplicated())
                .reason(bo.getReason())
                .message(bo.getMessage())
                .notice(bo.getNotice())
                .build());
    }

    /** 版本列表，最新版本在前；仅展示字段，不含哈希等内部契约值 */
    @GetMapping("/{documentId}/versions")
    public ServiceResult<List<DocumentVersionVO>> listVersions(@PathVariable Long documentId) {
        List<DocumentVersionVO> versions = documentVersionService.listVersions(documentId).stream()
                .map(bo -> DocumentVersionVO.builder()
                        .versionId(bo.getVersionId())
                        .versionNo(bo.getVersionNo())
                        .fileType(bo.getFileType())
                        .fileSize(bo.getFileSize())
                        .originalFilename(bo.getOriginalFilename())
                        .source(bo.getSource())
                        .createBy(bo.getCreateBy())
                        .createTime(bo.getCreateTime())
                        .build())
                .toList();
        return ServiceResult.ok(versions);
    }
}
