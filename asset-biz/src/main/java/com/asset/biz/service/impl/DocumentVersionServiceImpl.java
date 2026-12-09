package com.asset.biz.service.impl;

import com.asset.biz.bo.DocumentVersionBO;
import com.asset.biz.bo.UploadResultBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.hash.HashCalculator;
import com.asset.biz.normalizer.TextNormalizer;
import com.asset.biz.param.DocumentUploadParam;
import com.asset.biz.param.UploadIntent;
import com.asset.biz.parser.DocumentParser;
import com.asset.biz.service.DocumentService;
import com.asset.biz.service.DocumentVersionService;
import com.asset.biz.service.ProjectService;
import com.asset.biz.tos.TosUtil;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.biz.validator.FileValidator;
import com.asset.dao.entity.DocumentEntity;
import com.asset.dao.entity.DocumentVersionEntity;
import com.asset.dao.entity.ProjectEntity;
import com.asset.dao.mapper.DocumentVersionMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 文档版本服务实现：十步主流程编排。流程级约定见 {@link DocumentVersionService} 接口注释。
 */
@Slf4j
@Service
public class DocumentVersionServiceImpl implements DocumentVersionService {

    private final ProjectService projectService;
    private final DocumentService documentService;
    private final DocumentVersionMapper versionMapper;
    private final FileValidator fileValidator;
    private final Map<String, DocumentParser> parsers;
    private final TosUtil tosUtil;
    private final CurrentUserProvider currentUser;

    /**
     * 构造注入；解析策略列表按 fileType 建索引，新增格式只需新增策略 Bean。
     *
     * @param projectService  项目服务
     * @param documentService 文档服务
     * @param versionMapper  版本持久层
     * @param fileValidator  文件校验器
     * @param parserList     文档解析策略列表
     * @param tosUtil        TOS 工具
     * @param currentUser    当前用户来源
     */
    public DocumentVersionServiceImpl(ProjectService projectService,
                                      DocumentService documentService,
                                      DocumentVersionMapper versionMapper,
                                      FileValidator fileValidator,
                                      List<DocumentParser> parserList,
                                      TosUtil tosUtil,
                                      CurrentUserProvider currentUser) {
        this.projectService = projectService;
        this.documentService = documentService;
        this.versionMapper = versionMapper;
        this.fileValidator = fileValidator;
        this.parsers = parserList.stream()
                .collect(Collectors.toMap(DocumentParser::fileType, Function.identity()));
        this.tosUtil = tosUtil;
        this.currentUser = currentUser;
    }

    /**
     * 上传主流程：十步编排；步骤编号与 PRD 1.1.1 一一对应，见行内注释。
     *
     * @param param 上传入参
     * @return 上传结果（新建版本或判重命中）
     */
    @Override
    public UploadResultBO upload(DocumentUploadParam param) {
        // 步骤 1：项目必须存在且未删除
        ProjectEntity project = projectService.getActiveOrThrow(param.getProjectId());

        // 步骤 2：按意图确定 document_id 来源
        boolean isNewDocument = param.getIntent() == UploadIntent.NEW_DOCUMENT;
        DocumentEntity document = null;
        if (isNewDocument) {
            documentService.checkNameAvailable(project.getId(), param.getDocumentName());
        } else {
            document = documentService.getActiveOrThrow(param.getDocumentId());
            if (!document.getProjectId().equals(project.getId())) {
                throw new BizException(ErrorCodes.PARAM_INVALID, "文档不属于所选项目");
            }
        }

        // 步骤 3 / 4：体积、后缀、magic number / 编码
        byte[] content = param.getContent();
        String fileType = fileValidator.validate(param.getOriginalFilename(), content);

        // 步骤 5：raw 判重（新建文档无历史，跳过查询）
        String rawSha256 = HashCalculator.sha256OfBytes(content);
        if (document != null) {
            DocumentVersionEntity hit = versionMapper.selectByRawSha256(document.getId(), rawSha256);
            if (hit != null) {
                log.info("上传判重命中：文件字节完全相同 documentId={} hitVersionNo={}", document.getId(), hit.getVersionNo());
                return deduplicatedResult(hit, "IDENTICAL_FILE",
                        String.format("文件与 v%d 字节完全相同，未创建新版本", hit.getVersionNo()));
            }
        }

        // 步骤 6：解析 → 规范化 → normalized 哈希
        String parsedText = parserFor(fileType).parse(content);
        String normalizedText = TextNormalizer.normalize(parsedText);
        String normalizedSha256 = HashCalculator.sha256OfText(normalizedText);

        // 步骤 7：同文档 normalized 判重（幂等成功）；新建文档撞跨文档相同则拒绝
        if (document != null) {
            DocumentVersionEntity hit =
                    versionMapper.selectByNormalizedSha256(document.getId(), normalizedSha256);
            if (hit != null) {
                log.info("上传判重命中：文档内容相同 documentId={} hitVersionNo={}", document.getId(), hit.getVersionNo());
                return deduplicatedResult(hit, "CONTENT_UNCHANGED",
                        String.format("文档内容与 v%d 相同，未创建新版本", hit.getVersionNo()));
            }
        } else {
            DocumentVersionEntity cross = versionMapper
                    .selectByProjectIdAndNormalizedSha256(project.getId(), normalizedSha256);
            if (cross != null) {
                DocumentEntity other = documentService.getActiveOrThrow(cross.getDocumentId());
                throw new BizException(ErrorCodes.DOCUMENT_CONTENT_DUPLICATED,
                        String.format("内容与《%s》相同，请到该文档下上传新版本", other.getName()));
            }
        }

        // 步骤 8 前置：新建文档此时才落 document 行（校验与判重已全部通过）
        Long createdDocumentId = null;
        if (document == null) {
            document = documentService.create(project.getId(), param.getDocumentName());
            createdDocumentId = document.getId();
        }

        try {
            // 步骤 8：分配 version_no → 上传 TOS（键不含原始文件名，防路径穿越与重名覆盖）
            Integer maxVersionNo = versionMapper.selectMaxVersionNo(document.getId());
            int versionNo = (maxVersionNo == null ? 0 : maxVersionNo) + 1;
            String tosKey = project.getId() + "/" + document.getId() + "/" + versionNo;
            tosUtil.putBytes(tosKey, content);

            // 步骤 9：落库。唯一索引是并发争用的最终防线，当前不做重试（已知接受）
            DocumentVersionEntity entity = new DocumentVersionEntity();
            entity.setDocumentId(document.getId());
            entity.setVersionNo(versionNo);
            entity.setRawSha256(rawSha256);
            entity.setNormalizedTextSha256(normalizedSha256);
            entity.setNormalizerVersion(TextNormalizer.NORMALIZER_VERSION);
            entity.setTosKey(tosKey);
            entity.setOriginalFilename(param.getOriginalFilename());
            entity.setFileType(fileType);
            entity.setFileSize((long) content.length);
            entity.setSource(param.getSource());
            entity.setCreateBy(currentUser.getUserId());
            try {
                versionMapper.insert(entity);
            } catch (DuplicateKeyException e) {
                throw new BizException(ErrorCodes.VERSION_CONFLICT, "并发上传冲突，请重试");
            }

            // 步骤 10：返回 version_id。分流依据 versionNo：v1 → 1.2 首次生成 / v≥2 → 第二章变更维护（下游待实现）
            log.info("上传成功 documentId={} versionId={} versionNo={} fileType={}",
                    document.getId(), entity.getId(), versionNo, fileType);
            Long documentId = document.getId();
            return BeanUtilX.map(entity, UploadResultBO::new, (s, t) -> {
                t.setVersionId(s.getId());
                t.setDocumentId(documentId);
                t.setDeduplicated(false);
                t.setMessage(String.format("已创建 v%d", versionNo));
            });
        } catch (RuntimeException e) {
            if (createdDocumentId != null) {
                log.warn("上传失败，补偿删除本次创建的空文档 documentId={}", createdDocumentId);
                documentService.deleteEmptyDocument(createdDocumentId);
            }
            throw e;
        }
    }

    /**
     * 查询文档版本列表：校验文档存在后查版本列表，Entity → BO 仅保留展示字段。
     *
     * @param documentId 逻辑文档 id
     * @return 版本列表
     */
    @Override
    public List<DocumentVersionBO> listVersions(Long documentId) {
        documentService.getActiveOrThrow(documentId);
        return BeanUtilX.mapList(versionMapper.selectByDocumentId(documentId), DocumentVersionBO::new,
                (s, t) -> t.setVersionId(s.getId()));
    }

    /**
     * 按文件类型取解析策略；类型已过白名单，取不到属装配错误。
     *
     * @param fileType 文件类型
     * @return 解析策略
     */
    private DocumentParser parserFor(String fileType) {
        DocumentParser parser = parsers.get(fileType);
        if (parser == null) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "缺少解析器：" + fileType);
        }
        return parser;
    }

    /**
     * 组装判重命中返回：携带既有版本标识与命中原因，不产生任何写入。
     *
     * @param hit     判重命中的既有版本
     * @param reason  判重原因
     * @param message 结果说明
     * @return 上传结果
     */
    private UploadResultBO deduplicatedResult(DocumentVersionEntity hit, String reason, String message) {
        UploadResultBO bo = BeanUtilX.map(hit, UploadResultBO::new, (s, t) -> {
            t.setVersionId(s.getId());
            t.setReason(reason);
            t.setMessage(message);
        });
        bo.setDeduplicated(true);
        return bo;
    }
}
