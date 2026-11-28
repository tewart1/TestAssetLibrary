package com.asset.biz.service.impl;

import com.asset.biz.ai.AiBlock;
import com.asset.biz.ai.AiExtractionClient;
import com.asset.biz.ai.AiExtractionResult;
import com.asset.biz.ai.AiRequirement;
import com.asset.biz.ai.AiUncertainty;
import com.asset.biz.bo.ExtractionResultBO;
import com.asset.biz.bo.RequirementBO;
import com.asset.biz.bo.UncertaintyBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.parser.DocumentParser;
import com.asset.biz.service.DocumentService;
import com.asset.biz.service.RequirementExtractionService;
import com.asset.biz.tos.TosUtil;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentVersionEntity;
import com.asset.dao.entity.RequirementExtractionEntity;
import com.asset.dao.entity.RequirementItemEntity;
import com.asset.dao.mapper.DocumentVersionMapper;
import com.asset.dao.mapper.RequirementExtractionMapper;
import com.asset.dao.mapper.RequirementItemMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 1.2 编排实现：版本校验 → TOS 取原件解析 → 调 asset-ai → 落库前复核 → 事务替换。
 * 事务用 TransactionTemplate 而非 @Transactional：extract 内部调用替换逻辑，
 * 注解式事务在自调用下不生效，程序式边界更诚实。
 */
@Service
public class RequirementExtractionServiceImpl implements RequirementExtractionService {

    private static final Logger log = LoggerFactory.getLogger(RequirementExtractionServiceImpl.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> UNCERTAINTY_TYPES = Set.of("MISSING", "AMBIGUOUS", "CONFLICT");

    private final DocumentVersionMapper versionMapper;
    private final DocumentService documentService;
    private final TosUtil tosUtil;
    private final Map<String, DocumentParser> parsers;
    private final AiExtractionClient aiClient;
    private final RequirementItemMapper itemMapper;
    private final RequirementExtractionMapper extractionMapper;
    private final CurrentUserProvider currentUser;
    private final TransactionTemplate transactionTemplate;

    public RequirementExtractionServiceImpl(DocumentVersionMapper versionMapper,
                                            DocumentService documentService,
                                            TosUtil tosUtil,
                                            List<DocumentParser> parserList,
                                            AiExtractionClient aiClient,
                                            RequirementItemMapper itemMapper,
                                            RequirementExtractionMapper extractionMapper,
                                            CurrentUserProvider currentUser,
                                            TransactionTemplate transactionTemplate) {
        this.versionMapper = versionMapper;
        this.documentService = documentService;
        this.tosUtil = tosUtil;
        this.parsers = parserList.stream()
                .collect(Collectors.toMap(DocumentParser::fileType, Function.identity()));
        this.aiClient = aiClient;
        this.itemMapper = itemMapper;
        this.extractionMapper = extractionMapper;
        this.currentUser = currentUser;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public ExtractionResultBO extract(Long versionId) {
        long start = System.currentTimeMillis();
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }
        if (version.getVersionNo() != 1) {
            throw new BizException(ErrorCodes.EXTRACTION_VERSION_UNSUPPORTED,
                    "v" + version.getVersionNo() + " 属需求变更维护流程，尚未实现；当前仅支持 v1 提取");
        }
        documentService.getActiveOrThrow(version.getDocumentId());

        try {
            byte[] content = tosUtil.getBytes(version.getTosKey());
            DocumentParser parser = parsers.get(version.getFileType());
            if (parser == null) {
                throw new BizException(ErrorCodes.SYSTEM_ERROR, "缺少解析器：" + version.getFileType());
            }
            String text = parser.parse(content);

            AiExtractionResult result = aiClient.extract(versionId, version.getFileType(), text);
            verify(result, text);

            List<RequirementItemEntity> items = toEntities(result, versionId);
            RequirementExtractionEntity record = new RequirementExtractionEntity();
            record.setDocumentVersionId(versionId);
            record.setStatus(RequirementExtractionEntity.STATUS_SUCCESS);
            record.setModel(result.getModel());
            record.setPromptVersion(result.getPromptVersion());
            record.setBlockCount(result.getBlocks().size());
            record.setRequirementCount(items.size());
            record.setDurationMs(System.currentTimeMillis() - start);
            record.setCreateBy(currentUser.getUserId());

            transactionTemplate.executeWithoutResult(tx -> {
                itemMapper.deleteByVersionId(versionId);
                if (!items.isEmpty()) {
                    itemMapper.insertBatch(items);
                }
                extractionMapper.insert(record);
            });
            log.info("提取成功 versionId={} blocks={} requirements={} durationMs={}",
                    versionId, record.getBlockCount(), record.getRequirementCount(), record.getDurationMs());
            return toBO(versionId, record, items.stream().map(this::entityToBO).toList());
        } catch (RuntimeException e) {
            recordFailure(versionId, e.getMessage(), System.currentTimeMillis() - start);
            throw e;
        }
    }

    @Override
    public ExtractionResultBO getRequirements(Long versionId) {
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }
        List<RequirementBO> requirements = itemMapper.selectByVersionId(versionId).stream()
                .map(this::entityToBO)
                .toList();
        return toBO(versionId, extractionMapper.selectLatestByVersionId(versionId), requirements);
    }

    /**
     * 落库前复核（防跨进程契约漂移与幻觉）：
     * 块文本按行号逐字回放一致；需求引文 / 不确定性引文是块内容子串；
     * 需求定位与来源块一致；seq 非空且唯一。
     */
    private void verify(AiExtractionResult result, String text) {
        if (result.getBlocks() == null || result.getRequirements() == null) {
            throw invalid("返回缺少 blocks / requirements");
        }
        String[] lines = text.split("\n", -1);
        Map<String, AiBlock> blocks = result.getBlocks().stream()
                .collect(Collectors.toMap(AiBlock::getBlockId, Function.identity(), (a, b) -> {
                    throw invalid("块 id 重复：" + a.getBlockId());
                }));
        for (AiBlock block : result.getBlocks()) {
            if (block.getLineStart() == null || block.getLineEnd() == null
                    || block.getLineStart() < 1 || block.getLineEnd() < block.getLineStart()
                    || block.getLineEnd() > lines.length) {
                throw invalid("块 " + block.getBlockId() + " 行号区间非法");
            }
            String replay = String.join("\n",
                    Arrays.copyOfRange(lines, block.getLineStart() - 1, block.getLineEnd()));
            if (!replay.equals(block.getText())) {
                throw invalid("块 " + block.getBlockId() + " 文本与原文行区间不一致");
            }
        }
        Set<Integer> seqs = new HashSet<>();
        for (AiRequirement req : result.getRequirements()) {
            AiBlock block = blocks.get(req.getBlockId());
            if (block == null) {
                throw invalid("需求引用了不存在的块：" + req.getBlockId());
            }
            if (req.getSeq() == null || !seqs.add(req.getSeq())) {
                throw invalid("需求 seq 缺失或重复：" + req.getSeq());
            }
            if (req.getSourceQuote() == null || req.getSourceQuote().isEmpty()
                    || !block.getText().contains(req.getSourceQuote())) {
                throw invalid("需求 R" + req.getSeq() + " 引文不是来源块的逐字子串");
            }
            if (!block.getLineStart().equals(req.getLineStart())
                    || !block.getLineEnd().equals(req.getLineEnd())) {
                throw invalid("需求 R" + req.getSeq() + " 定位与来源块不一致");
            }
            if (req.getUncertainties() != null) {
                for (AiUncertainty unc : req.getUncertainties()) {
                    if (!UNCERTAINTY_TYPES.contains(unc.getType())) {
                        throw invalid("不确定性类型非法：" + unc.getType());
                    }
                    if (unc.getQuote() == null || !block.getText().contains(unc.getQuote())) {
                        throw invalid("需求 R" + req.getSeq() + " 不确定性引文不是来源块子串");
                    }
                }
            }
        }
    }

    private BizException invalid(String reason) {
        return new BizException(ErrorCodes.EXTRACTION_RESULT_INVALID, "提取结果复核失败：" + reason);
    }

    private List<RequirementItemEntity> toEntities(AiExtractionResult result, Long versionId) {
        List<RequirementItemEntity> items = new ArrayList<>();
        for (AiRequirement req : result.getRequirements()) {
            RequirementItemEntity entity = new RequirementItemEntity();
            entity.setDocumentVersionId(versionId);
            entity.setSeq(req.getSeq());
            entity.setTitle(req.getTitle());
            entity.setBlockId(req.getBlockId());
            entity.setHeadingPath(writeJson(req.getHeadingPath() == null ? List.of() : req.getHeadingPath()));
            entity.setLineStart(req.getLineStart());
            entity.setLineEnd(req.getLineEnd());
            entity.setSourceQuote(req.getSourceQuote());
            entity.setBusinessRules(writeJson(req.getBusinessRules() == null ? List.of() : req.getBusinessRules()));
            entity.setAcceptanceCriteria(writeJson(req.getAcceptanceCriteria() == null ? List.of() : req.getAcceptanceCriteria()));
            entity.setUncertainties(writeJson(req.getUncertainties() == null ? List.of() : req.getUncertainties()));
            entity.setCreateBy(currentUser.getUserId());
            items.add(entity);
        }
        return items;
    }

    private RequirementBO entityToBO(RequirementItemEntity entity) {
        return RequirementBO.builder()
                .seq(entity.getSeq())
                .title(entity.getTitle())
                .blockId(entity.getBlockId())
                .headingPath(readJson(entity.getHeadingPath(), new TypeReference<List<String>>() {}))
                .lineStart(entity.getLineStart())
                .lineEnd(entity.getLineEnd())
                .sourceQuote(entity.getSourceQuote())
                .businessRules(readJson(entity.getBusinessRules(), new TypeReference<List<String>>() {}))
                .acceptanceCriteria(readJson(entity.getAcceptanceCriteria(), new TypeReference<List<String>>() {}))
                .uncertainties(readJson(entity.getUncertainties(), new TypeReference<List<UncertaintyBO>>() {}))
                .build();
    }

    private ExtractionResultBO toBO(Long versionId, RequirementExtractionEntity record, List<RequirementBO> requirements) {
        ExtractionResultBO.ExtractionResultBOBuilder builder = ExtractionResultBO.builder()
                .versionId(versionId)
                .requirements(requirements);
        if (record != null) {
            builder.status(record.getStatus())
                    .model(record.getModel())
                    .promptVersion(record.getPromptVersion())
                    .blockCount(record.getBlockCount())
                    .requirementCount(record.getRequirementCount())
                    .errorMessage(record.getErrorMessage())
                    .durationMs(record.getDurationMs())
                    .extractionTime(record.getCreateTime());
        }
        return builder.build();
    }

    /** 失败记录落库自身失败时只记日志，不掩盖原始异常 */
    private void recordFailure(Long versionId, String message, long durationMs) {
        try {
            RequirementExtractionEntity record = new RequirementExtractionEntity();
            record.setDocumentVersionId(versionId);
            record.setStatus(RequirementExtractionEntity.STATUS_FAILED);
            record.setErrorMessage(message == null ? "未知错误"
                    : message.substring(0, Math.min(message.length(), 1000)));
            record.setDurationMs(durationMs);
            record.setCreateBy(currentUser.getUserId());
            extractionMapper.insert(record);
        } catch (RuntimeException e) {
            log.error("失败执行记录落库失败 versionId={}", versionId, e);
        }
    }

    private String writeJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "JSON 序列化失败：" + e.getMessage());
        }
    }

    private <T> T readJson(String json, TypeReference<T> type) {
        try {
            return JSON.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "JSON 反序列化失败：" + e.getMessage());
        }
    }
}
