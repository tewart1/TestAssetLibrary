package com.asset.biz.service.impl;

import com.asset.biz.ai.AiBlock;
import com.asset.biz.ai.AiExtractionClient;
import com.asset.biz.ai.AiExtractionResult;
import com.asset.biz.ai.AiRequirement;
import com.asset.biz.ai.AiUncertainty;
import com.asset.biz.bo.ExtractionResultBO;
import com.asset.biz.bo.PageBO;
import com.asset.biz.bo.RequirementBO;
import com.asset.biz.bo.RequirementPageBO;
import com.asset.biz.bo.UncertaintyBO;
import com.asset.biz.common.BeanUtilX;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.common.PageQuery;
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
import com.asset.dao.param.RequirementPageParam;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 需求提取服务实现：版本校验 → TOS 取原件解析 → 调 asset-ai → 落库前复核 → 事务替换。
 * 事务用 TransactionTemplate 而非 @Transactional：extract 内部调用替换逻辑，
 * 注解式事务在自调用下不生效，程序式边界更诚实。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RequirementExtractionServiceImpl implements RequirementExtractionService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> UNCERTAINTY_TYPES = Set.of("MISSING", "AMBIGUOUS", "CONFLICT");

    /**
     * Markdown 转义解包 + 行内格式剥除（与 Python 闸门侧 app.pipeline 共享同一契约，改动须两侧同步）：
     * \| → |、\\ → \；列表/标题符与 `**` 加粗、`*` 斜体、`` ` `` 行内代码剥除（仅块侧）。
     * 背景：模型把转义/格式标记读作渲染语义，引文里没有反斜杠与星号；
     * 严格逐字校验会误杀忠实引用。复核语义“先严格后等价”，剥除只作用块侧，
     * 引文侧字符永不削减——伪造方向依然拒杀；已知代价：原文含字面星号（3*4）
     * 被剥后伪造“345”可能蒙混，需求文档中可忽略。
     */
    private static final Pattern MD_ESCAPE = Pattern.compile("\\\\([\\\\`*_{}\\[\\]()#+\\-.!|~<>])");
    private static final Pattern LIST_OR_HEADING = Pattern.compile("^[ \\t]*(?:[-*+•]|#{1,6})[ \\t]+", Pattern.MULTILINE);
    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern ITALIC = Pattern.compile("\\*(.+?)\\*");
    private static final Pattern CODE_SPAN = Pattern.compile("`(.+?)`");

    private final DocumentVersionMapper versionMapper;
    private final DocumentService documentService;
    private final TosUtil tosUtil;
    private final Map<String, DocumentParser> parsers;
    private final AiExtractionClient aiClient;
    private final RequirementItemMapper itemMapper;
    private final RequirementExtractionMapper extractionMapper;
    private final CurrentUserProvider currentUser;
    private final TransactionTemplate transactionTemplate;

    /**
     * 同步提取：版本校验 → 取原文 → 调 asset-ai → 落库前复核 → 事务内整版本替换。
     *
     * @param versionId 文档版本 id
     * @return 提取结果（执行摘要 + 全量需求条目）
     */
    @Override
    public ExtractionResultBO extract(Long versionId) {
        // 计时起点：durationMs 覆盖整个编排（含 TOS 下载与 LLM 调用），落入执行记录供观测
        long start = System.currentTimeMillis();

        // ---- 前置校验（try 之外）----
        // 这三类失败不落 FAILED 执行记录：请求本身不合法，提取从未开始，不算一次"执行"。
        // 版本不存在
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }
        // 仅 v1 开放：v≥2 属第二章变更维护流程，明确拒绝而非静默跳过（PRD 1.2.1）
        if (version.getVersionNo() != 1) {
            throw new BizException(ErrorCodes.EXTRACTION_VERSION_UNSUPPORTED,
                    "v" + version.getVersionNo() + " 属需求变更维护流程，尚未实现；当前仅支持 v1 提取");
        }
        // 所属文档已软删则拒绝：删除的文档不应再产生新资产
        documentService.getActiveOrThrow(version.getDocumentId());

        try {
            // ---- 第 1 步：取原文 ----
            // 从 TOS 下载原件字节，复用 1.1 的解析策略得纯文本。
            // 注意用的是"保留结构的原始解析产物"，不是规范化文本（那只用于哈希，PRD 1.1.2）。
            // Python 侧不接触 TOS / DB，纯文本由这里传过去，保持其无状态。
            byte[] content = tosUtil.getBytes(version.getTosKey());
            DocumentParser parser = parsers.get(version.getFileType());
            if (parser == null) {
                // 文件类型在 1.1 已过白名单，取不到解析器属装配错误而非用户错误
                throw new BizException(ErrorCodes.SYSTEM_ERROR, "缺少解析器：" + version.getFileType());
            }
            String text = parser.parse(content);
            // NBSP（U+00A0）对模型不可见：tokenizer 将其当普通空白，模型输出的引文里必然是
            // 普通空格，逐字引文校验（Python 闸门 2 + Java 复核）必然失败。钉钉文档导出的
            // Markdown 尤其多发（实测某 PRD 单块含 220 个）。送提取前统一替换为普通空格；
            // 切块 / 引文校验两侧均基于替换后的同一文本，行号回放契约不受影响。
            // 注意：这里不是 TextNormalizer——那个只用于哈希，且会 NFKC 改变可见字符。
            text = text.replace('\u00A0', ' ');

            // ---- 第 2 步：调 asset-ai 提取管道 ----
            // 同步 HTTP（超时默认 1h，大文档逐块串行可达分钟级）。Python 内部完成切块 / 逐块 LLM / 三道闸门 / 重试；
            // 连接失败、管道整体失败、返回体不可解析分别转译为三类 BizException（见 AiExtractionClient）
            AiExtractionResult result = aiClient.extract(versionId, version.getFileType(), text);

            // ---- 第 3 步：落库前复核 ----
            // 不信任跨进程返回：块文本按行号逐字回放、引文必须是块内容子串、定位一致、seq 唯一。
            // Python 已查过一遍，这里重查防的是两侧契约漂移（Java 是系统记录方，守最后一道门）
            verify(result, text);

            // ---- 第 4 步：组装落库对象（尚未写库）----
            // 需求条目：JSON 列（标题路径 / 规则 / 验收 / 不确定性）在此序列化为字符串
            List<RequirementItemEntity> items = toEntities(result, versionId);
            // 执行记录：每次执行追加一条、只增不改。成功记录带模型名 / 提示词版本 / 块数 / 需求数，
            // 供后续评估"哪个模型哪个提示词提得好"；失败记录在 catch 里落
            RequirementExtractionEntity record = new RequirementExtractionEntity();
            record.setDocumentVersionId(versionId);
            record.setStatus(RequirementExtractionEntity.STATUS_SUCCESS);
            record.setModel(result.getModel());
            record.setPromptVersion(result.getPromptVersion());
            record.setBlockCount(result.getBlocks().size());
            record.setRequirementCount(items.size());
            record.setDurationMs(System.currentTimeMillis() - start);
            record.setCreateBy(currentUser.getUserId());

            // ---- 第 5 步：事务内整版本替换 ----
            // 三个写操作必须同生共死：删旧条目 → 插新条目 → 落执行记录。
            // 任一失败整体回滚，旧结果原样保留——不会出现"旧的删了新的没插"的半份状态。
            // 用 TransactionTemplate 而非 @Transactional：本方法是类内自调用场景，注解式事务不生效
            transactionTemplate.executeWithoutResult(tx -> {
                itemMapper.deleteByVersionId(versionId);
                // 空列表跳过插入：MyBatis 批量 insert 的 VALUES 为空会拼出非法 SQL；
                // 全文档都是背景说明时合法地得到 0 条需求，仍要落 SUCCESS 记录
                if (!items.isEmpty()) {
                    itemMapper.insertBatch(items);
                }
                extractionMapper.insert(record);
            });
            log.info("提取成功 versionId={} blocks={} requirements={} durationMs={}",
                    versionId, record.getBlockCount(), record.getRequirementCount(), record.getDurationMs());

            // Entity → BO：JSON 列反序列化回列表字段，供 web 层转 VO 展示
            return toBO(versionId, record, BeanUtilX.mapList(items, RequirementBO::new, this::fillRequirementBO));
        } catch (RuntimeException e) {
            // ---- 失败收口 ----
            // 上面任何一步失败（TOS 读取 / AI 调用 / 复核 / 写库）都走到这里：
            // 1) 落一条 FAILED 执行记录（含原因与耗时）——失败可诊断，前端能展示、可重跑；
            //    此时需求表零写入（事务未开始或已回滚），版本本体零影响
            // 2) 原异常继续上抛，由 GlobalExceptionHandler 转成 ServiceResult.fail 给前端。
            //    这里只记录、不吞异常：吞掉会让前端误以为成功
            recordFailure(versionId, e.getMessage(), System.currentTimeMillis() - start);
            throw e;
        }
    }

    /**
     * 查询当前生效全量需求条目 + 最近一次执行摘要。
     *
     * @param versionId 文档版本 id
     * @return 提取结果（执行摘要 + 全量需求条目）
     */
    @Override
    public ExtractionResultBO getRequirements(Long versionId) {
        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }

        List<RequirementBO> requirements = BeanUtilX.mapList(itemMapper.selectByVersionId(versionId),
                RequirementBO::new, this::fillRequirementBO);
        return toBO(versionId, extractionMapper.selectLatestByVersionId(versionId), requirements);
    }

    /**
     * 分页查询需求条目 + 最近一次执行摘要。
     *
     * @param versionId 文档版本 id
     * @param page      分页参数
     * @return 执行摘要 + 当前页需求条目
     */
    @Override
    public RequirementPageBO pageRequirements(Long versionId, PageQuery page) {
        // Service 复核分页参数，不完全依赖上层校验
        String check = page.check();
        if (StringUtils.hasText(check)) {
            throw new BizException(ErrorCodes.PARAM_INVALID, check);
        }

        DocumentVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            log.info("分页查询需求条目：版本不存在 versionId={} pageNum={} pageSize={}",
                    versionId, page.getPageNum(), page.getPageSize());
            throw new BizException(ErrorCodes.VERSION_NOT_FOUND, "文档版本不存在：" + versionId);
        }

        RequirementPageParam param = new RequirementPageParam();
        param.setDocumentVersionId(versionId);
        param.setOffset(page.offset());
        param.setPageSize(page.getPageSize());

        long total = itemMapper.countByVersionId(param);
        if (total == 0) {
            log.info("分页查询需求条目：无数据 versionId={}（尚未提取或提取结果为空）", versionId);
        }
        List<RequirementBO> records = BeanUtilX.mapList(itemMapper.selectPageByVersionId(param),
                RequirementBO::new, this::fillRequirementBO);

        PageBO<RequirementBO> pageBO = new PageBO<>(total, page.getPageNum(), page.getPageSize(), records);
        return toPageBO(versionId, extractionMapper.selectLatestByVersionId(versionId), pageBO);
    }

    /**
     * 落库前复核（防跨进程契约漂移与幻觉）：
     * 块文本按行号逐字回放一致；需求引文 / 不确定性引文是块内容子串；
     * 需求定位与来源块一致；seq 非空且唯一。
     *
     * @param result AI 提取结果
     * @param text   送提取的纯文本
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
                    || !quoteSupported(req.getSourceQuote(), block.getText())) {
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
                    if (unc.getQuote() == null || !quoteSupported(unc.getQuote(), block.getText())) {
                        throw invalid("需求 R" + req.getSeq() + " 不确定性引文不是来源块子串");
                    }
                }
            }
        }
    }

    /**
     * 构造提取结果复核失败异常。
     *
     * @param reason 失败原因
     * @return 业务异常
     */
    private BizException invalid(String reason) {
        return new BizException(ErrorCodes.EXTRACTION_RESULT_INVALID, "提取结果复核失败：" + reason);
    }

    /**
     * 引文复核三级匹配：严格子串 → 转义等价 → 块侧去格式等价。剥除仅作用块侧，引文侧永不削减。
     *
     * @param quote      引文
     * @param blockText  块文本
     * @return 引文是否被块文本支持
     */
    private static boolean quoteSupported(String quote, String blockText) {
        if (blockText.contains(quote)) {
            return true;
        }
        String unescapedQuote = MD_ESCAPE.matcher(quote).replaceAll("$1");
        String unescapedBlock = MD_ESCAPE.matcher(blockText).replaceAll("$1");
        return unescapedBlock.contains(unescapedQuote)
                || stripInlineFormatting(unescapedBlock).contains(unescapedQuote);
    }

    /**
     * 列表/标题符先行，再剥成对加粗、斜体、行内代码；与 Python 侧 _strip_inline_formatting 逐条对应。
     *
     * @param s 块文本
     * @return 去格式后的块文本
     */
    private static String stripInlineFormatting(String s) {
        String r = LIST_OR_HEADING.matcher(s).replaceAll("");
        r = BOLD.matcher(r).replaceAll("$1");
        r = ITALIC.matcher(r).replaceAll("$1");
        r = CODE_SPAN.matcher(r).replaceAll("$1");
        return r;
    }

    /**
     * AI 需求 → 落库 Entity；JSON 列在此序列化为字符串。
     *
     * @param result    AI 提取结果
     * @param versionId 文档版本 id
     * @return 待落库需求条目实体列表
     */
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
            entity.setUncertainties(writeJson(req.getUncertainties() == null ? List.of() : req.getUncertainties()));
            entity.setCreateBy(currentUser.getUserId());
            items.add(entity);
        }
        return items;
    }

    /**
     * 需求条目 BO 差异字段补充：JSON 列反序列化回列表字段，供 web 层转 VO 展示。
     *
     * @param entity 需求条目实体
     * @param bo     需求条目 BO
     */
    private void fillRequirementBO(RequirementItemEntity entity, RequirementBO bo) {
        bo.setHeadingPath(readJson(entity.getHeadingPath(), new TypeReference<List<String>>() {
        }));
        bo.setBusinessRules(readJson(entity.getBusinessRules(), new TypeReference<List<String>>() {
        }));
        bo.setUncertainties(readJson(entity.getUncertainties(), new TypeReference<List<UncertaintyBO>>() {
        }));
    }

    /**
     * 执行记录 + 需求列表组装为全量查询 / 生成返回对象。
     *
     * @param versionId    文档版本 id
     * @param record       最近一次执行记录（可能为 null）
     * @param requirements 需求条目列表
     * @return 提取结果 BO
     */
    private ExtractionResultBO toBO(Long versionId, RequirementExtractionEntity record,
                                   List<RequirementBO> requirements) {
        ExtractionResultBO bo = BeanUtilX.map(record, ExtractionResultBO::new,
                (s, t) -> t.setExtractionTime(s.getCreateTime()));
        if (bo == null) {
            bo = new ExtractionResultBO();
        }
        bo.setVersionId(versionId);
        bo.setRequirements(requirements);
        return bo;
    }

    /**
     * 分页版执行记录 → BO：执行记录摘要同名拷贝 + 差异字段手动补。
     *
     * @param versionId 文档版本 id
     * @param record    最近一次执行记录（可能为 null）
     * @param page     当前页需求条目
     * @return 分页结果 BO
     */
    private RequirementPageBO toPageBO(Long versionId, RequirementExtractionEntity record,
                                       PageBO<RequirementBO> page) {
        RequirementPageBO bo = BeanUtilX.map(record, RequirementPageBO::new,
                (s, t) -> t.setExtractionTime(s.getCreateTime()));
        if (bo == null) {
            bo = new RequirementPageBO();
        }
        bo.setVersionId(versionId);
        bo.setPage(page);
        return bo;
    }

    /**
     * 落失败执行记录；失败记录落库自身失败时只记日志，不掩盖原始异常。
     *
     * @param versionId  文档版本 id
     * @param message    失败原因
     * @param durationMs 耗时毫秒
     */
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

    /**
     * 对象序列化为 JSON 字符串。
     *
     * @param value 任意对象
     * @return JSON 字符串
     */
    private String writeJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "JSON 序列化失败：" + e.getMessage());
        }
    }

    /**
     * JSON 字符串反序列化为指定类型。
     *
     * @param json JSON 字符串
     * @param type 目标类型
     * @return 目标对象
     */
    private <T> T readJson(String json, TypeReference<T> type) {
        try {
            return JSON.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCodes.SYSTEM_ERROR, "JSON 反序列化失败：" + e.getMessage());
        }
    }
}
