package com.asset.biz.ai;

import com.asset.biz.bo.RequirementBO;
import com.asset.biz.bo.TestSkillBO;
import com.asset.biz.bo.TestSkillBO.TestSkillContent;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用例生成客户端传输层测试：本地 HttpServer 模拟 asset-ai，
 * 重点验证含 LocalDateTime 的 TestSkillBO 可正常序列化，且内部字段不出请求体。
 */
class AiGenerateCasesClientTest {

    private HttpServer server;
    private AiGenerateCasesClient client;
    private final AtomicReference<String> requestBody = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        ExtractionProperties props = new ExtractionProperties();
        props.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.setTimeoutMs(5000);
        client = new AiGenerateCasesClient(props);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private void respond(int status, String body) {
        server.createContext("/generate-cases", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }

    /** createTime 非空：触发旧缺陷（Jackson 无 JSR310 模块序列化 LocalDateTime 必炸）的形态 */
    private TestSkillBO skill() {
        TestSkillBO skill = new TestSkillBO();
        skill.setId(700L);
        skill.setName("默认测试规范");
        skill.setDescription("功能类规范");
        skill.setStatus("ACTIVE");
        skill.setVersionNo(2);
        skill.setCreateTime(LocalDateTime.of(2026, 11, 30, 12, 0));
        skill.setContent(new TestSkillContent("自定义提示词"));
        return skill;
    }

    private RequirementBO requirement() {
        RequirementBO requirement = new RequirementBO();
        requirement.setSeq(1);
        requirement.setTitle("登录失败提示");
        requirement.setBlockId("B1");
        requirement.setHeadingPath(List.of("登录"));
        requirement.setLineStart(1);
        requirement.setLineEnd(3);
        requirement.setSourceQuote("用户名或密码错误时提示「账号或密码错误」。");
        requirement.setBusinessRules(List.of("用户名或密码错误时提示「账号或密码错误」"));
        requirement.setUncertainties(List.of());
        return requirement;
    }

    @Test
    @DisplayName("200：请求体只含契约字段（无 create_time），返回体 snake_case 正确映射")
    void successMapping() {
        respond(200, """
                {"version_id":500,"model":"m1","prompt_version":2,
                 "cases":[{"seq":1,"title":"密码错误提示账号或密码错误","preconditions":["已打开登录页"],
                   "steps":["输入错误密码"],"expected_result":"提示账号或密码错误",
                   "priority":"P1","case_type":"异常","risk_points":["提示不明确"],
                   "requirement_seq":1,"requirement_title":"登录失败提示"}]}
                """);

        AiTestCaseGenerationResult result =
                client.generate(500L, List.of(requirement()), skill());

        String sent = requestBody.get();
        assertTrue(sent.contains("\"name\":\"默认测试规范\""));
        assertTrue(sent.contains("\"version_no\":2"));
        assertTrue(sent.contains("\"prompt\":\"自定义提示词\""));
        assertTrue(sent.contains("\"seq\":1"));  // RequirementBO.seq 落请求体
        assertFalse(sent.contains("create_time"));
        assertFalse(sent.contains("description"));
        assertFalse(sent.contains("\"id\":700"));

        assertEquals("m1", result.getModel());
        assertEquals(2, result.getPromptVersion());
        AiTestCaseDraft draft = result.getCases().get(0);
        assertEquals("提示账号或密码错误", draft.getExpectedResult());
        assertEquals("异常", draft.getCaseType());
        assertEquals("登录失败提示", draft.getRequirementTitle());
    }

    @Test
    @DisplayName("422：服务端整体失败 → CASE_GENERATION_FAILED，携带 message")
    void failureTranslated() {
        respond(422, "{\"message\":\"用例生成重试耗尽：覆盖检查失败\"}");

        BizException e = assertThrows(BizException.class,
                () -> client.generate(500L, List.of(requirement()), skill()));

        assertEquals(ErrorCodes.CASE_GENERATION_FAILED, e.getCode());
        assertTrue(e.getMessage().contains("重试耗尽"));
    }
}
