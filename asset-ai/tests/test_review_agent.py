"""评审 Agent 单测：mock LLM，验证 Agent 循环、协议纠错、四道报告闸门与步数上限。"""

import json

import pytest

from app.review_agent import (
    MAX_TOOL_STEPS,
    REVIEW_PROMPT_VERSION,
    ReviewError,
    build_user_prompt,
    run_review_cases,
    validate_report,
)
from app.schema import ReviewCasesRequest, ReviewCase, ReviewRequirement, Uncertainty


TEXT = "# 登录\n\n用户名或密码错误时提示「账号或密码错误」。\n\n验证码错误时提示验证码错误。系统响应尽量快。"
# md 单标题小节：整段一个块 B1，行号 1-5

REQ1 = ReviewRequirement(
    seq=1,
    title="登录失败提示",
    block_id="B1",
    source_quote="用户名或密码错误时提示「账号或密码错误」。",
    business_rules=["用户名或密码错误时提示「账号或密码错误」"],
    uncertainties=[Uncertainty(type="AMBIGUOUS", description="响应时间不明确", quote="系统响应尽量快")],
)
REQ2 = ReviewRequirement(
    seq=2,
    title="验证码提示",
    block_id="B1",
    source_quote="验证码错误时提示验证码错误。",
    business_rules=[],
    uncertainties=[],
)


def _case(seq, requirement_seq, requirement_title):
    return ReviewCase(
        seq=seq,
        title=f"{requirement_title}用例",
        preconditions=["已打开登录页"],
        steps=["输入错误凭据", "点击登录"],
        expected_result="提示账号或密码错误" if seq == 1 else "提示验证码错误",
        priority="P1",
        case_type="异常",
        risk_points=[],
        requirement_seq=requirement_seq,
        requirement_title=requirement_title,
    )


def _request():
    return ReviewCasesRequest(
        version_id=1,
        file_type="md",
        text=TEXT,
        requirements=[REQ1, REQ2],
        cases=[_case(1, 1, "登录失败提示"), _case(2, 2, "验证码提示")],
    )


def _report():
    return {
        "overall": "PASS_WITH_CONCERNS",
        "coverage": [
            {"requirement_seq": 1, "case_seqs": [1], "case_types": ["异常"], "gap": None},
            {"requirement_seq": 2, "case_seqs": [2], "case_types": ["异常"], "gap": "缺少正向用例"},
        ],
        "findings": [{
            "case_seq": 1,
            "issue_type": "EXPECTED_NOT_VERIFIABLE",
            "severity": "HIGH",
            "evidence_quote": "提示账号或密码错误",
            "suggestion": "明确错误码与提示文案",
        }],
        "uncertainty_risks": [{
            "requirement_seq": 1,
            "type": "AMBIGUOUS",
            "quote": "系统响应尽量快",
            "affected_case_seqs": [1],
        }],
        "unchecked_items": [],
    }


def _tool(name, args=None):
    return json.dumps({"tool": name, "args": args or {}}, ensure_ascii=False)


def _final(report=None):
    return json.dumps({"final_report": report if report is not None else _report()},
                      ensure_ascii=False)


class FakeLlm:
    """按脚本返回，记录调用次数与消息轨迹。"""

    model = "fake-model"

    def __init__(self, responses):
        self.responses = list(responses)
        self.calls = 0
        self.messages_log = []

    def chat(self, system, messages):
        self.messages_log.append([dict(m) for m in messages])
        resp = self.responses[min(self.calls, len(self.responses) - 1)]
        self.calls += 1
        if isinstance(resp, Exception):
            raise resp
        return resp


# ----------------------------------------------------------------------
# Agent 循环：工具调用 → 交卷
# ----------------------------------------------------------------------

def test_tool_then_report():
    llm = FakeLlm([_tool("list_requirements"), _final()])
    resp = run_review_cases(_request(), llm)

    assert llm.calls == 2
    assert resp.tool_step_count == 1
    assert resp.model == "fake-model"
    assert resp.prompt_version == REVIEW_PROMPT_VERSION
    assert resp.report.overall == "PASS_WITH_CONCERNS"
    assert len(resp.report.findings) == 1
    # 工具结果以用户消息回传：第二轮的消息里应含工具结果
    assert any("工具结果（list_requirements）" in m["content"] for m in llm.messages_log[1])


def test_get_case_tool_roundtrip():
    llm = FakeLlm([_tool("get_case", {"seq": 1}), _final()])
    run_review_cases(_request(), llm)
    tool_result = next(m["content"] for m in llm.messages_log[1] if m["role"] == "user")
    assert "登录失败提示用例" in tool_result


def test_unknown_tool_feedback_not_fatal():
    """未知工具返回错误说明，Agent 循环继续而非整体失败——模型可自纠。"""
    llm = FakeLlm([_tool("nonexistent_tool"), _final()])
    resp = run_review_cases(_request(), llm)
    assert resp.tool_step_count == 1
    assert any("未知工具" in m["content"] for m in llm.messages_log[1])


def test_protocol_error_then_recover():
    llm = FakeLlm(["不是 JSON", _final()])
    resp = run_review_cases(_request(), llm)
    assert llm.calls == 2
    assert any("不符合协议" in m["content"] for m in llm.messages_log[1])
    assert resp.tool_step_count == 0


def test_turns_exhausted():
    llm = FakeLlm(["坏输出"])
    with pytest.raises(ReviewError, match="轮次耗尽"):
        run_review_cases(_request(), llm)


def test_tool_step_limit_forces_report(monkeypatch):
    """工具步数达上限后不再执行新工具，强制要求直接交卷。"""
    monkeypatch.setattr("app.review_agent.MAX_TOOL_STEPS", 2)
    llm = FakeLlm([_tool("find_cases"), _tool("find_cases"), _tool("find_cases"), _final()])
    resp = run_review_cases(_request(), llm)

    assert resp.tool_step_count == 2
    assert any("步数已达上限" in m["content"] for m in llm.messages_log[3])


# ----------------------------------------------------------------------
# 报告闸门：幻觉引用 / 证据子串 / 覆盖完整性 / 风险来源
# ----------------------------------------------------------------------

def test_hallucinated_case_rejected_then_fixed():
    bad = _report()
    bad["findings"][0]["case_seq"] = 99
    llm = FakeLlm([_final(bad), _final()])
    resp = run_review_cases(_request(), llm)

    assert llm.calls == 2
    assert any("case_seq 不存在" in m["content"] for m in llm.messages_log[1])
    assert resp.report.findings[0].case_seq == 1


def test_evidence_not_substring_rejected():
    bad = _report()
    bad["findings"][0]["evidence_quote"] = "这句证据在用例和原文里都不存在"
    llm = FakeLlm([_final(bad)])
    with pytest.raises(ReviewError, match="轮次耗尽"):
        run_review_cases(_request(), llm)
    assert any("禁止编造证据" in m["content"] for m in llm.messages_log[-1])


def test_coverage_missing_rejected():
    bad = _report()
    bad["coverage"] = bad["coverage"][:1]  # 漏掉需求 2
    llm = FakeLlm([_final(bad)])
    with pytest.raises(ReviewError, match="轮次耗尽"):
        run_review_cases(_request(), llm)
    assert any("未评审的需求" in m["content"] for m in llm.messages_log[-1])


def test_risk_type_mismatch_rejected():
    """风险项的 (requirement_seq, type) 对不上已有不确定性 → 拒绝。"""
    bad = _report()
    bad["uncertainty_risks"][0]["type"] = "CONFLICT"  # 需求 1 只有 AMBIGUOUS
    llm = FakeLlm([_final(bad)])
    with pytest.raises(ReviewError, match="轮次耗尽"):
        run_review_cases(_request(), llm)
    assert any("不存在类型为 CONFLICT" in m["content"] for m in llm.messages_log[-1])


def test_finding_must_have_exactly_one_target():
    """同时提供 case_seq 与 requirement_seq → 拒绝。"""
    bad = _report()
    bad["findings"][0]["requirement_seq"] = 1  # case_seq 已有
    with pytest.raises(ValueError, match="必须且只能提供"):
        validate_report(bad, _ctx())


def test_block_contract_mismatch():
    """需求引用的块在文本中不存在（跨进程契约漂移）→ 整体失败。"""
    req = _request()
    req = req.model_copy(update={"requirements": [
        REQ1.model_copy(update={"block_id": "B9"}), REQ2]})
    with pytest.raises(ReviewError, match="不同源"):
        run_review_cases(req, FakeLlm([_final()]))


def _ctx():
    from app.chunker import chunk
    from app.review_agent import ReviewContext
    req = _request()
    return ReviewContext(req, chunk(req.text, req.file_type))


# ----------------------------------------------------------------------
# 输入上下文：摘要自取，不塞全文
# ----------------------------------------------------------------------

def test_user_prompt_contains_summary_not_full_text():
    user = build_user_prompt(_request())
    assert '"version_id": 1' in user
    assert "登录失败提示" in user
    # 原文全文与用例步骤细节不进初始上下文，由模型经工具自取
    assert "用户名或密码错误时提示" not in user
    assert "输入错误凭据" not in user


def test_max_tool_steps_reasonable():
    """步数上限防发散：默认值应落在既有文档规模（约 70 块 / 42 需求）可收敛的量级。"""
    assert 5 <= MAX_TOOL_STEPS <= 30


def test_risk_quote_normalized_to_authoritative():
    """quote 不匹配时程序直接规范化为权威引文，不退回模型自纠。

    根因回放：temperature=0 下同一上下文得到同一输出，退回反馈即使带出
    正确引文，模型仍可能连续 13 轮重复同一错误直至轮次耗尽；而 quote 的
    权威值由 (requirement_seq, type) 唯一确定，程序替换等价于枚举规范化。
    """
    bad = _report()
    bad["uncertainty_risks"][0]["quote"] = "响应时间不明确"  # 模型自造，非原文引文
    llm = FakeLlm([_final(bad)])
    resp = run_review_cases(_request(), llm)
    assert llm.calls == 1  # 单次提交即通过，无退回
    assert resp.report.uncertainty_risks[0].quote == "系统响应尽量快"
