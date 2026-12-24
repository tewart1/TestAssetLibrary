package com.asset.web.controller;

import com.asset.biz.bo.DocumentVersionBO;
import com.asset.biz.bo.UploadResultBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.param.DocumentUploadParam;
import com.asset.biz.param.UploadIntent;
import com.asset.biz.service.DocumentService;
import com.asset.biz.service.DocumentVersionService;
import com.asset.dao.entity.DocumentEntity;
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
     * 查询项目内文档列表，供前端"为已有文档上传新版本"选择文档。
     *
     * @param projectId 项目 id
     * @return 文档列表
     */
    @GetMapping
    public ServiceResult<List<DocumentVO>> listByProject(@RequestParam Long projectId) {

        List<DocumentEntity> documentEntities = documentService.listByProject(projectId);

        List<DocumentVO> documents = BeanUtilX.mapList(documentEntities, DocumentVO::new);

        return ServiceResult.success(documents);
    }

    /**
     * 删除文档；版本与原件保留，列表不再可见。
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
     * 上传入口：入参校验 → Query 转 Param → 十步编排 → 返回上传结果。。
     *
     * 上传文件是使用MultipartFile，所以是 multipart/form-data 的请求体，该请求体已经被浏览器或客户端切分成了多个独立的“部分”（part），每个部分都有自己的名称和内容类型（比如一个部分叫 file 是文件，另一个部分叫 documentName 是文本）
     * 所以就只能用 @ModelAttribute：把请求参数按名称绑定到 DocumentUploadQuery 对象的属性上 而不能使用@RequestBody
     * 。
     * @RequestBody： 读取整个HTTP 请求体，并把它作为一个整体，交给 HttpMessageConverter 反序列化成一个对象（通常是 JSON 或 XML）。
     *
     * @ModelAttribute： 不读取整个请求体，而是从 Spring 已经解析好的“请求参数”中，按名称逐个取值，绑定到对象的属性上
     *
     * 1. 查找或创建对象
     * Spring 不会直接 new 一个对象就开始填数据，而是先按顺序尝试获取：
     * 从模型中取：检查 @SessionAttributes 或之前 @ModelAttribute 方法是否已放入同名对象。
     * 通过转换器取：如果参数名（如 account）恰好匹配 URI 路径变量，且有对应的 Converter，就用它转换。
     * 兜底创建：如果都没有，才调用默认无参构造器实例化一个空对象。你的 DocumentUploadQuery 就是走这一步。
     *
     * 2. 数据绑定（核心）
     * 拿到空对象后，Spring 的 WebDataBinder 开始工作：它会遍历请求中所有的参数，将参数名与对象中的属性名进行匹配。一旦名称匹配，就进行必要的类型转换（比如 String 转 Integer），然后调用 setter 方法把值填进去。
     *
     * 3. 处理绑定结果
     * 如果某个字段类型转换失败（比如把 abc 转成数字），默认会抛出异常。
     *
     * 4. 放入模型
     * 绑定完成后，这个填充好的对象会被自动放入模型（Model）中，供后续视图渲染或逻辑使用。
     *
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
            t.setDocumentName(s.getDocumentName().trim());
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
