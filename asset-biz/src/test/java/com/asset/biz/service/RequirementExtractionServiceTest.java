package com.asset.biz.service;

import com.asset.biz.ai.AiBlock;
import com.asset.biz.ai.AiExtractionClient;
import com.asset.biz.ai.AiExtractionResult;
import com.asset.biz.ai.AiRequirement;
import com.asset.biz.ai.AiUncertainty;
import com.asset.biz.bo.ExtractionResultBO;
import com.asset.biz.bo.RequirementPageBO;
import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.common.PageQuery;
import com.asset.biz.parser.MdParser;
import com.asset.biz.service.impl.RequirementExtractionServiceImpl;
import com.asset.biz.tos.TosUtil;
import com.asset.biz.user.CurrentUserProvider;
import com.asset.dao.entity.DocumentEntity;
import com.asset.dao.entity.DocumentVersionEntity;
import com.asset.dao.entity.RequirementExtractionEntity;
import com.asset.dao.entity.RequirementItemEntity;
import com.asset.dao.mapper.DocumentVersionMapper;
import com.asset.dao.mapper.RequirementExtractionMapper;
import com.asset.dao.mapper.RequirementItemMapper;
import com.asset.dao.param.RequirementPageParam;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 1.2 编排的业务正确性：v1 门槛、落库前复核（逐字回放 + 引文子串）、
 * 事务替换顺序、失败落 FAILED 记录且不写半份需求数据。
 * asset-ai / DB / TOS 用 Mockito 隔离；解析走真实 MdParser。
 */
class RequirementExtractionServiceTest {

    private static final Long VERSION_ID = 500L;
    private static final Long DOCUMENT_ID = 10L;
    private static final String TEXT = "## 登录\n\n密码错误时提示「账号或密码错误」。";
    private static final String QUOTE = "密码错误时提示「账号或密码错误」。";

    private DocumentVersionMapper versionMapper;
    private DocumentService documentService;
    private TosUtil tosUtil;
    private AiExtractionClient aiClient;
    private RequirementItemMapper itemMapper;
    private RequirementExtractionMapper extractionMapper;
    private RequirementExtractionService service;

    @BeforeEach
    void setUp() {
        versionMapper = mock(DocumentVersionMapper.class);
        documentService = mock(DocumentService.class);
        tosUtil = mock(TosUtil.class);
        aiClient = mock(AiExtractionClient.class);
        itemMapper = mock(RequirementItemMapper.class);
        extractionMapper = mock(RequirementExtractionMapper.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.getUserId()).thenReturn(1L);
        when(documentService.getActiveOrThrow(DOCUMENT_ID)).thenReturn(new DocumentEntity());
        // mock 事务管理器：execute 直接跑回调，事务边界行为由集成验收覆盖
        TransactionTemplate tx = new TransactionTemplate(mock(PlatformTransactionManager.class));
        // 构造器已改 Lombok @RequiredArgsConstructor：parsers 为 fileType → 策略的 Map
        // （生产环境由 Spring 按 Bean 名注入，见 @Component("md")）
        service = new RequirementExtractionServiceImpl(versionMapper, documentService, tosUtil,
                Map.of("md", new MdParser()), aiClient, itemMapper, extractionMapper, currentUser, tx);
    }

    private DocumentVersionEntity version(int versionNo) {
        DocumentVersionEntity v = new DocumentVersionEntity();
        v.setId(VERSION_ID);
        v.setDocumentId(DOCUMENT_ID);
        v.setVersionNo(versionNo);
        v.setFileType("md");
        v.setTosKey("100/10/" + versionNo);
        return v;
    }

    private void stubVersionAndContent(int versionNo) {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(versionNo));
        when(tosUtil.getBytes("100/10/" + versionNo)).thenReturn(TEXT.getBytes(StandardCharsets.UTF_8));
    }

    /** 与 TEXT 完全一致的成功返回：B1 覆盖 1..3 行 */
    private AiExtractionResult validResult() {
        AiBlock block = new AiBlock();
        block.setBlockId("B1");
        block.setHeadingPath(List.of("登录"));
        block.setLineStart(1);
        block.setLineEnd(3);
        block.setText(TEXT);

        AiUncertainty unc = new AiUncertainty();
        unc.setType("MISSING");
        unc.setDescription("缺少明确约束条件");
        unc.setQuote(QUOTE);

        AiRequirement req = new AiRequirement();
        req.setSeq(1);
        req.setTitle("登录失败提示");
        req.setBlockId("B1");
        req.setHeadingPath(List.of("登录"));
        req.setLineStart(1);
        req.setLineEnd(3);
        req.setSourceQuote(QUOTE);
        req.setBusinessRules(List.of(QUOTE));
        req.setUncertainties(List.of(unc));

        AiExtractionResult result = new AiExtractionResult();
        result.setVersionId(VERSION_ID);
        result.setModel("test-model");
        result.setPromptVersion(1);
        result.setBlocks(List.of(block));
        result.setRequirements(List.of(req));
        return result;
    }

    @Test
    @DisplayName("成功：复核通过 → 事务内先删后插 → SUCCESS 执行记录")
    void successReplacesInTransaction() {
        stubVersionAndContent(1);
        when(aiClient.extract(VERSION_ID, "md", TEXT)).thenReturn(validResult());

        ExtractionResultBO bo = service.extract(VERSION_ID);

        InOrder order = inOrder(itemMapper, extractionMapper);
        order.verify(itemMapper).deleteByVersionId(VERSION_ID);
        order.verify(itemMapper).insertBatch(anyList());
        order.verify(extractionMapper).insert(any(RequirementExtractionEntity.class));

        ArgumentCaptor<RequirementExtractionEntity> record =
                ArgumentCaptor.forClass(RequirementExtractionEntity.class);
        verify(extractionMapper).insert(record.capture());
        assertEquals("SUCCESS", record.getValue().getStatus());
        assertEquals(1, record.getValue().getRequirementCount());
        assertEquals(1, record.getValue().getBlockCount());

        assertEquals("SUCCESS", bo.getStatus());
        assertEquals(1, bo.getRequirements().size());
        assertEquals(QUOTE, bo.getRequirements().get(0).getSourceQuote());
        assertEquals(List.of("登录"), bo.getRequirements().get(0).getHeadingPath());
        assertEquals("MISSING", bo.getRequirements().get(0).getUncertainties().get(0).getType());
    }

    @Test
    @DisplayName("v≥2 明确拒绝，不触达 AI 与需求表")
    void versionTwoRejected() {
        stubVersionAndContent(2);
        BizException e = assertThrows(BizException.class, () -> service.extract(VERSION_ID));
        assertEquals(ErrorCodes.EXTRACTION_VERSION_UNSUPPORTED, e.getCode());
        verifyNoInteractions(aiClient, itemMapper, extractionMapper);
    }

    @Test
    @DisplayName("版本不存在 → VERSION_NOT_FOUND")
    void versionNotFound() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(null);
        BizException e = assertThrows(BizException.class, () -> service.extract(VERSION_ID));
        assertEquals(ErrorCodes.VERSION_NOT_FOUND, e.getCode());
        verifyNoInteractions(aiClient, itemMapper, extractionMapper);
    }

    @Test
    @DisplayName("AI 失败：落 FAILED 记录，不写需求数据，原异常上抛")
    void aiFailureRecordsFailedRun() {
        stubVersionAndContent(1);
        when(aiClient.extract(VERSION_ID, "md", TEXT))
                .thenThrow(new BizException(ErrorCodes.EXTRACTION_FAILED, "需求提取失败：块 B1 重试耗尽"));

        BizException e = assertThrows(BizException.class, () -> service.extract(VERSION_ID));
        assertEquals(ErrorCodes.EXTRACTION_FAILED, e.getCode());
        verify(itemMapper, never()).insertBatch(anyList());
        verify(itemMapper, never()).deleteByVersionId(anyLong());
        ArgumentCaptor<RequirementExtractionEntity> record =
                ArgumentCaptor.forClass(RequirementExtractionEntity.class);
        verify(extractionMapper).insert(record.capture());
        assertEquals("FAILED", record.getValue().getStatus());
        assertTrue(record.getValue().getErrorMessage().contains("重试耗尽"));
    }

    @Test
    @DisplayName("复核：Markdown 转义等价——块内 \\|、引文 | → 通过（先严格后等价）")
    void escapedPipeQuoteAccepted() {
        String text = "## 码段规则\n\n各段位数：标识(4)\\|批次(7)\\|序列(10)。";
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(tosUtil.getBytes("100/10/1")).thenReturn(text.getBytes(StandardCharsets.UTF_8));
        // 模型输出的引文不带转义反斜杠：严格 contains 不过，转义等价复核应通过
        when(aiClient.extract(VERSION_ID, "md", text))
                .thenReturn(resultWith(text, "标识(4)|批次(7)|序列(10)"));

        ExtractionResultBO bo = service.extract(VERSION_ID);

        assertEquals("SUCCESS", bo.getStatus());
        assertEquals(1, bo.getRequirements().size());
    }

    @Test
    @DisplayName("复核：转义等价不放过编造——解包后仍非子串则拒绝")
    void fabricatedQuoteStillRejectedAfterUnescape() {
        String text = "## 码段规则\n\n各段位数：标识(4)\\|批次(7)\\|序列(10)。";
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(tosUtil.getBytes("100/10/1")).thenReturn(text.getBytes(StandardCharsets.UTF_8));
        // 引文改了数字：解包转义后依然不是块内容子串
        when(aiClient.extract(VERSION_ID, "md", text))
                .thenReturn(resultWith(text, "标识(4)|批次(99)"));

        BizException e = assertThrows(BizException.class, () -> service.extract(VERSION_ID));
        assertEquals(ErrorCodes.EXTRACTION_RESULT_INVALID, e.getCode());
        verify(itemMapper, never()).insertBatch(anyList());
    }

    @Test
    @DisplayName("复核：行内格式等价——块内 *   **项**：描述，引文丢标记 → 通过")
    void inlineFormattingQuoteAccepted() {
        String text = "## 条码采集\n\n*   **错误扫码校验**：校验“包装类型”与扫码字段是否一致。";
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(tosUtil.getBytes("100/10/1")).thenReturn(text.getBytes(StandardCharsets.UTF_8));
        when(aiClient.extract(VERSION_ID, "md", text))
                .thenReturn(resultWith(text, "错误扫码校验：校验“包装类型”与扫码字段是否一致。"));

        ExtractionResultBO bo = service.extract(VERSION_ID);

        assertEquals("SUCCESS", bo.getStatus());
        assertEquals(1, bo.getRequirements().size());
    }

    @Test
    @DisplayName("复核：去格式等价不放过编造——改内容一个字照样拒绝")
    void fabricatedQuoteRejectedAfterFormatStrip() {
        String text = "## 条码采集\n\n*   **错误扫码校验**：校验“包装类型”与扫码字段是否一致。";
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(tosUtil.getBytes("100/10/1")).thenReturn(text.getBytes(StandardCharsets.UTF_8));
        when(aiClient.extract(VERSION_ID, "md", text))
                .thenReturn(resultWith(text, "错误扫码校验：校验“包装类型”与扫码字段是否不一致。"));

        BizException e = assertThrows(BizException.class, () -> service.extract(VERSION_ID));
        assertEquals(ErrorCodes.EXTRACTION_RESULT_INVALID, e.getCode());
        verify(itemMapper, never()).insertBatch(anyList());
    }

    /** 块覆盖 1..3 行且文本逐字回放；quote 为模型实际输出（允许与块文本存在转义形态差） */
    private AiExtractionResult resultWith(String text, String quote) {
        AiBlock block = new AiBlock();
        block.setBlockId("B1");
        block.setHeadingPath(List.of("码段规则"));
        block.setLineStart(1);
        block.setLineEnd(3);
        block.setText(text);

        AiRequirement req = new AiRequirement();
        req.setSeq(1);
        req.setTitle("码段结构");
        req.setBlockId("B1");
        req.setHeadingPath(List.of("码段规则"));
        req.setLineStart(1);
        req.setLineEnd(3);
        req.setSourceQuote(quote);
        req.setBusinessRules(List.of(quote));
        req.setUncertainties(List.of());

        AiExtractionResult result = new AiExtractionResult();
        result.setVersionId(VERSION_ID);
        result.setModel("test-model");
        result.setPromptVersion(1);
        result.setBlocks(List.of(block));
        result.setRequirements(List.of(req));
        return result;
    }

    @Test
    @DisplayName("复核：编造引文 → EXTRACTION_RESULT_INVALID + FAILED 记录")
    void fabricatedQuoteRejected() {
        stubVersionAndContent(1);
        AiExtractionResult result = validResult();
        result.getRequirements().get(0).setSourceQuote("模型编造的引文");
        when(aiClient.extract(VERSION_ID, "md", TEXT)).thenReturn(result);

        BizException e = assertThrows(BizException.class, () -> service.extract(VERSION_ID));
        assertEquals(ErrorCodes.EXTRACTION_RESULT_INVALID, e.getCode());
        verify(itemMapper, never()).insertBatch(anyList());
        verify(extractionMapper).insert(any(RequirementExtractionEntity.class));
    }

    @Test
    @DisplayName("复核：块文本与原文行区间不一致（契约漂移）→ 拒绝")
    void blockTextMismatchRejected() {
        stubVersionAndContent(1);
        AiExtractionResult result = validResult();
        result.getBlocks().get(0).setText("被篡改的块文本");
        when(aiClient.extract(VERSION_ID, "md", TEXT)).thenReturn(result);

        BizException e = assertThrows(BizException.class, () -> service.extract(VERSION_ID));
        assertEquals(ErrorCodes.EXTRACTION_RESULT_INVALID, e.getCode());
        verify(itemMapper, never()).insertBatch(anyList());
    }

    @Test
    @DisplayName("复核：需求定位与来源块不一致 → 拒绝")
    void requirementLocationMismatchRejected() {
        stubVersionAndContent(1);
        AiExtractionResult result = validResult();
        result.getRequirements().get(0).setLineStart(2);
        when(aiClient.extract(VERSION_ID, "md", TEXT)).thenReturn(result);

        BizException e = assertThrows(BizException.class, () -> service.extract(VERSION_ID));
        assertEquals(ErrorCodes.EXTRACTION_RESULT_INVALID, e.getCode());
    }

    @Test
    @DisplayName("查询：从未提取 → status 为 null、需求为空")
    void getRequirementsNeverExtracted() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        when(itemMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of());
        when(extractionMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);

        ExtractionResultBO bo = service.getRequirements(VERSION_ID);
        assertNull(bo.getStatus());
        assertTrue(bo.getRequirements().isEmpty());
    }

    @Test
    @DisplayName("查询：JSON 列反序列化为列表字段")
    void getRequirementsParsesJsonColumns() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        RequirementItemEntity entity = new RequirementItemEntity();
        entity.setSeq(1);
        entity.setTitle("登录失败提示");
        entity.setBlockId("B1");
        entity.setHeadingPath("[\"登录\"]");
        entity.setLineStart(1);
        entity.setLineEnd(3);
        entity.setSourceQuote(QUOTE);
        entity.setBusinessRules("[\"" + QUOTE + "\"]");
        entity.setUncertainties("[{\"type\":\"MISSING\",\"description\":\"缺少明确约束条件\",\"quote\":\"" + QUOTE + "\"}]");
        when(itemMapper.selectByVersionId(VERSION_ID)).thenReturn(List.of(entity));
        when(extractionMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(null);

        ExtractionResultBO bo = service.getRequirements(VERSION_ID);
        assertEquals(List.of("登录"), bo.getRequirements().get(0).getHeadingPath());
        assertEquals(List.of(QUOTE), bo.getRequirements().get(0).getBusinessRules());
        assertEquals("MISSING", bo.getRequirements().get(0).getUncertainties().get(0).getType());
    }

    // ---------- 分页查询 ----------

    @Test
    @DisplayName("分页：对象参数传递 offset/pageSize，返回摘要 + 当前页")
    void pageRequirementsReturnsCurrentPage() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        RequirementExtractionEntity record = new RequirementExtractionEntity();
        record.setStatus("SUCCESS");
        record.setCreateTime(java.time.LocalDateTime.of(2026, 1, 1, 10, 0));
        when(extractionMapper.selectLatestByVersionId(VERSION_ID)).thenReturn(record);
        when(itemMapper.countByVersionId(any(RequirementPageParam.class))).thenReturn(5L);
        RequirementItemEntity first = new RequirementItemEntity();
        first.setSeq(3);
        first.setTitle("登录失败提示");
        first.setHeadingPath("[\"登录\"]");
        first.setBusinessRules("[]");
        first.setUncertainties("[]");
        when(itemMapper.selectPageByVersionId(any(RequirementPageParam.class))).thenReturn(List.of(first));

        PageQuery page = new PageQuery();
        page.setPageNum(2);
        page.setPageSize(2);
        RequirementPageBO bo = service.pageRequirements(VERSION_ID, page);

        // 对象参数携带正确的分页信息（offset = (2-1)*2）
        ArgumentCaptor<RequirementPageParam> param =
                ArgumentCaptor.forClass(RequirementPageParam.class);
        verify(itemMapper).selectPageByVersionId(param.capture());
        assertEquals(VERSION_ID, param.getValue().getDocumentVersionId());
        assertEquals(2, param.getValue().getOffset());
        assertEquals(2, param.getValue().getPageSize());

        assertEquals(VERSION_ID, bo.getVersionId());
        assertEquals("SUCCESS", bo.getStatus());
        assertEquals(5L, bo.getPage().getTotal());
        assertEquals(1, bo.getPage().getRecords().size());
        assertEquals(3, bo.getPage().getRecords().get(0).getSeq());
    }

    @Test
    @DisplayName("分页：pageSize 超上限 → PARAM_INVALID")
    void pageRequirementsInvalidPageSizeRejected() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(version(1));
        PageQuery page = new PageQuery();
        page.setPageNum(1);
        page.setPageSize(101);
        BizException e = assertThrows(BizException.class,
                () -> service.pageRequirements(VERSION_ID, page));
        assertEquals(ErrorCodes.PARAM_INVALID, e.getCode());
        verifyNoInteractions(itemMapper);
    }

    @Test
    @DisplayName("分页：版本不存在 → VERSION_NOT_FOUND")
    void pageRequirementsVersionNotFound() {
        when(versionMapper.selectById(VERSION_ID)).thenReturn(null);
        BizException e = assertThrows(BizException.class,
                () -> service.pageRequirements(VERSION_ID, new PageQuery()));
        assertEquals(ErrorCodes.VERSION_NOT_FOUND, e.getCode());
        verifyNoInteractions(itemMapper);
    }
}
