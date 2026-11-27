package com.asset.biz.service.impl;

import com.asset.biz.bo.DocumentVersionBO;
import com.asset.biz.bo.UploadResultBO;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 十步主流程编排实现。当前唯一实现；接口与实现分离沿用参考项目约定。
 * 流程级约定见 {@link DocumentVersionService} 接口注释。
 */
@Service
public class DocumentVersionServiceImpl implements DocumentVersionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentVersionServiceImpl.class);

    private final ProjectService projectService;
    private final DocumentService documentService;
    private final DocumentVersionMapper versionMapper;
    private final FileValidator fileValidator;
    private final Map<String, DocumentParser> parsers;
    private final TosUtil tosUtil;
    private final CurrentUserProvider currentUser;

    /** 构造注入；解析策略列表按 fileType 建索引，新增格式只需新增策略 Bean */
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

    /** 十步编排；步骤编号与 PRD 1.1.1 一一对应，见行内注释 */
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
            return UploadResultBO.builder()
                    .versionId(entity.getId())
                    .documentId(document.getId())
                    .versionNo(versionNo)
                    .deduplicated(false)
                    .message(String.format("已创建 v%d", versionNo))
                    .build();
        } catch (RuntimeException e) {
            if (createdDocumentId != null) {
                log.warn("上传失败，补偿删除本次创建的空文档 documentId={}", createdDocumentId);
                documentService.deleteEmptyDocument(createdDocumentId);
            }
            throw e;
        }
    }

    /** 校验文档存在后查版本列表，Entity → BO 仅保留展示字段 */
    @Override
    public List<DocumentVersionBO> listVersions(Long documentId) {
        documentService.getActiveOrThrow(documentId);
        return versionMapper.selectByDocumentId(documentId).stream()
                .map(entity -> DocumentVersionBO.builder()
                        .versionId(entity.getId())
                        .versionNo(entity.getVersionNo())
                        .fileType(entity.getFileType())
                        .fileSize(entity.getFileSize())
                        .originalFilename(entity.getOriginalFilename())
                        .source(entity.getSource())
                        .createBy(entity.getCreateBy())
                        .createTime(entity.getCreateTime())
                        .build())
                .collect(Collectors.toList());
    }

    /** 按文件类型取解析策略；类型已过白名单，取不到属装配错误 */
    private DocumentParser parserFor(String fileType) {
        DocumentParser parser = parsers.get(fileType);
        if (parser == null) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "缺少解析器：" + fileType);
        }
        return parser;
    }

    /** 组装判重命中返回：携带既有版本标识与命中原因，不产生任何写入 */
    private UploadResultBO deduplicatedResult(DocumentVersionEntity hit, String reason, String message) {
        return UploadResultBO.builder()
                .versionId(hit.getId())
                .documentId(hit.getDocumentId())
                .versionNo(hit.getVersionNo())
                .deduplicated(true)
                .reason(reason)
                .message(message)
                .build();
    }
}
