package com.asset.biz.ai;

import com.asset.biz.common.BizException;
import com.asset.biz.common.ErrorCodes;
import com.asset.biz.config.ExtractionProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 客户端传输层测试：本地 HttpServer 模拟 asset-ai，验证 snake_case 映射与异常转译。
 */
class AiExtractionClientTest {

    private HttpServer server;
    private AiExtractionClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        ExtractionProperties props = new ExtractionProperties();
        props.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.setTimeoutMs(5000);
        client = new AiExtractionClient(props);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private void respond(int status, String body) {
        server.createContext("/extract", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }

    @Test
    @DisplayName("200：snake_case 字段正确映射")
    void successMapping() {
        respond(200, """
                {"version_id":500,"model":"m1","prompt_version":1,
                 "blocks":[{"block_id":"B1","heading_path":["登录"],"line_start":1,"line_end":3,"text":"原文"}],
                 "requirements":[{"seq":1,"title":"t","block_id":"B1","heading_path":["登录"],
                   "line_start":1,"line_end":3,"source_quote":"原文",
                   "business_rules":["原文"],"acceptance_criteria":[],
                   "uncertainties":[{"type":"MISSING","description":"d","quote":"原文"}]}]}
                """);
        AiExtractionResult result = client.extract(500L, "md", "原文");
        assertEquals("m1", result.getModel());
        assertEquals(1, result.getPromptVersion());
        assertEquals("B1", result.getBlocks().get(0).getBlockId());
        assertEquals(1, result.getRequirements().get(0).getLineStart());
        assertEquals("MISSING", result.getRequirements().get(0).getUncertainties().get(0).getType());
    }

    @Test
    @DisplayName("422：管道整体失败 → EXTRACTION_FAILED，携带服务端 message")
    void pipelineFailureTranslated() {
        respond(422, "{\"message\":\"块 B1 重试耗尽：引文不是子串\"}");
        BizException e = assertThrows(BizException.class, () -> client.extract(500L, "md", "原文"));
        assertEquals(ErrorCodes.EXTRACTION_FAILED, e.getCode());
        assertTrue(e.getMessage().contains("重试耗尽"));
    }

    @Test
    @DisplayName("服务未启动 → AI_SERVICE_UNAVAILABLE")
    void connectionRefusedTranslated() {
        server.stop(0);
        BizException e = assertThrows(BizException.class, () -> client.extract(500L, "md", "原文"));
        assertEquals(ErrorCodes.AI_SERVICE_UNAVAILABLE, e.getCode());
    }
}
