package com.asset.web.controller;

import com.asset.biz.bo.DocumentVersionBO;
import com.asset.biz.bo.UploadResultBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.common.ErrorCodes;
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
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
 * 1.1 文档接入入口。入参校验失败直接返回失败结果，业务失败由全局异常处理收口。
 */
@Slf4j
@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentVersionService documentVersionService;
    private final DocumentService documentService;

    /**
     * 项目内文档列表，供前端"为已有文档上传新版本"选择文档。
     *
     * @param projectId 项目 id
     * @return 文档列表
     */
    @GetMapping
    public ServiceResult<List<DocumentVO>> listByProject(@RequestParam Long projectId) {
        List<DocumentVO> documents = BeanUtilX.mapList(
                documentService.listByProject(projectId), DocumentVO::new);
        return ServiceResult.success(documents);
    }

    /**
     * 软删除文档；版本与原件保留，列表不再可见。
     *
     * @param documentId 文档 id
     * @return 空结果
     */
    @DeleteMapping("/{documentId}")
    public ServiceResult<Void> delete(@PathVariable Long documentId) {
        documentService.delete(documentId);
        return ServiceResult.success(null);
    }

    /**
     * 上传入口（multipart）：入参校验 → Query 转 Param → 十步编排 → 返回上传结果。
     * 文件读取失败走未预期异常分支，由全局异常处理收口。
     *
     * @param file  上传文件
     * @param query 表单字段
     * @return 上传结果
     * @throws IOException 文件读取失败
     */
    @PostMapping("/upload")
    public ServiceResult<UploadResultVO> upload(@RequestParam("file") MultipartFile file,
                                                @ModelAttribute DocumentUploadQuery query) throws IOException {
        String check = query.check();
        if (StringUtils.hasText(check)) {
            return ServiceResult.fail(check);
        }
        if (file.isEmpty()) {
            return ServiceResult.fail(ErrorCodes.FILE_EMPTY, "上传文件为空");
        }

        // 必要例外：intent 枚举转换与文件字段注入超出同名拷贝能力，仅差异字段手动设置
        DocumentUploadParam param = BeanUtilX.map(query, DocumentUploadParam::new, (s, t) -> {
            t.setIntent(UploadIntent.valueOf(s.getIntent()));
            t.setDocumentName(s.getDocumentName() == null ? null : s.getDocumentName().trim());
        });
        param.setOriginalFilename(file.getOriginalFilename());
        param.setContent(file.getBytes());

        UploadResultBO bo = documentVersionService.upload(param);
        return ServiceResult.success(BeanUtilX.map(bo, UploadResultVO::new));
    }

    /**
     * 版本列表，最新版本在前；仅展示字段，不含哈希等内部契约值。
     *
     * @param documentId 文档 id
     * @return 版本列表
     */
    @GetMapping("/{documentId}/versions")
    public ServiceResult<List<DocumentVersionVO>> listVersions(@PathVariable Long documentId) {
        List<DocumentVersionBO> versions = documentVersionService.listVersions(documentId);
        return ServiceResult.success(BeanUtilX.mapList(versions, DocumentVersionVO::new));
    }
}
