"""用例生成管道单测：mock LLM，验证固定结构 / 追溯 / 覆盖 / 重试。"""

import json

import pytest

from app.case_generator import (
    CaseGenerationError,
    DEFAULT_PROMPT,
    FIXED_OUTPUT_CONTRACT,
    build_user_prompt,
    get_system_prompt,
    run_generate_cases,
)
from app.schema import GenerateCasesRequest, RequirementForCase, CaseTestSkill


REQ = RequirementForCase(
    seq=1,
    title="登录失败提示",
    block_id="B1",
    source_quote="用户名或密码错误时提示「账号或密码错误」。",
    business_rules=["用户名或密码错误时提示「账号或密码错误」"],
    uncertainties=[],
)

SKILL = CaseTestSkill(
    name="默认测试规范",
    version_no=1,
    content={"prompt": "自定义提示词：只关注登录错误提示的异常与边界路径。"},
)


def _request():
    return GenerateCasesRequest(version_id=1, requirements=[REQ], test_skill=SKILL)


def _ok_json():
    return json.dumps({
        "cases": [{
            "seq": 1,
            "title": "密码错误提示账号或密码错误",
            "preconditions": ["已打开登录页"],
            "steps": ["输入错误密码", "点击登录"],
            "expected_result": "提示账号或密码错误",
            "priority": "P1",
            "case_type": "异常",
            "risk_points": ["错误提示不明确"],
            "requirement_seq": 1,
            "requirement_title": "登录失败提示",
        }],
    }, ensure_ascii=False)


class FakeLlm:
    """按脚本返回，并记录调用次数。"""

    model = "fake-model"

    def __init__(self, responses):
        self.responses = list(responses)
        self.calls = 0
        self.feedbacks = []

    def generate_cases(self, req, error_feedback=None):
        self.feedbacks.append(error_feedback)
        resp = self.responses[min(self.calls, len(self.responses) - 1)]
        self.calls += 1
        if isinstance(resp, Exception):
            raise resp
        return resp


def test_success():
    llm = FakeLlm([_ok_json()])
    resp = run_generate_cases(_request(), llm)
    assert llm.calls == 1
    assert resp.model == "fake-model"
    assert resp.prompt_version == 2
    assert len(resp.cases) == 1
    assert resp.cases[0].requirement_seq == 1


def test_schema_violation_rejected():
    llm = FakeLlm(['{"cases": []}'])
    with pytest.raises(CaseGenerationError, match="重试耗尽"):
        run_generate_cases(_request(), llm)


def test_missing_requirement_rejected():
    data = json.loads(_ok_json())
    data["cases"][0]["requirement_seq"] = 99
    llm = FakeLlm([json.dumps(data, ensure_ascii=False)])
    with pytest.raises(CaseGenerationError, match="重试耗尽"):
        run_generate_cases(_request(), llm)


def test_traceability_title_mismatch_rejected():
    data = json.loads(_ok_json())
    data["cases"][0]["requirement_title"] = "改写标题"
    llm = FakeLlm([json.dumps(data, ensure_ascii=False)])
    with pytest.raises(CaseGenerationError, match="重试耗尽"):
        run_generate_cases(_request(), llm)


def test_retry_then_success():
    llm = FakeLlm(["坏输出", _ok_json()])
    resp = run_generate_cases(_request(), llm)
    assert llm.calls == 2
    assert llm.feedbacks[0] is None
    assert llm.feedbacks[1]
    assert len(resp.cases) == 1


def test_two_requirements_coverage():
    second = RequirementForCase(
        seq=2,
        title="验证码错误",
        block_id="B2",
        source_quote="验证码错误时提示验证码错误。",
        business_rules=[],
        uncertainties=[],
    )
    req = GenerateCasesRequest(version_id=1, requirements=[REQ, second], test_skill=SKILL)
    ok = json.loads(_ok_json())
    ok["cases"].append({
        "seq": 2,
        "title": "验证码错误提示",
        "preconditions": [],
        "steps": ["输入错误验证码"],
        "expected_result": "提示验证码错误",
        "priority": "P1",
        "case_type": "异常",
        "risk_points": [],
        "requirement_seq": 2,
        "requirement_title": "验证码错误",
    })
    llm = FakeLlm([json.dumps(ok, ensure_ascii=False)])
    resp = run_generate_cases(req, llm)
    assert len(resp.cases) == 2


# ----------------------------------------------------------------------
# 提示词拼装：自定义提示词 + 系统强制固定输出契约
# ----------------------------------------------------------------------

DB_FIELDS = (
    "seq", "title", "preconditions", "steps", "expected_result",
    "priority", "case_type", "risk_points", "requirement_seq", "requirement_title",
)


def test_system_prompt_custom_appends_fixed_contract():
    """自定义提示词在场，且固定输出契约紧随其后、含全部数据库字段。"""
    prompt = get_system_prompt(_request())
    assert "自定义提示词" in prompt
    assert "系统固定输出契约" in prompt
    assert prompt.index("自定义提示词") < prompt.index("系统固定输出契约")
    for field in DB_FIELDS:
        assert field in prompt


def test_system_prompt_blank_falls_back_to_default():
    """prompt 留空 / 空 dict 回退默认策略提示词，固定契约仍在。"""
    for content in ({}, {"prompt": ""}, {"prompt": "   "}):
        skill = CaseTestSkill(name="默认", version_no=1, content=content)
        req = GenerateCasesRequest(version_id=1, requirements=[REQ], test_skill=skill)
        prompt = get_system_prompt(req)
        assert "资深测试工程师" in prompt
        assert "系统固定输出契约" in prompt
        for field in DB_FIELDS:
            assert field in prompt


def test_system_prompt_contract_overrides_wording_present():
    """固定契约显式声明优先级高于自定义指令。"""
    assert "高于上方任何自定义指令" in FIXED_OUTPUT_CONTRACT


def test_user_prompt_excludes_skill_prompt():
    """prompt 已进 system 提示，user 消息不再重复携带。"""
    user = build_user_prompt(_request())
    assert "自定义提示词" not in user
    assert '"prompt"' not in user
    assert "默认测试规范" in user  # 其余 skill 元信息仍在


# ----------------------------------------------------------------------
# 分批生成：批间拆分、全局重排、单批失败定位
# ----------------------------------------------------------------------

def _second_req():
    return RequirementForCase(
        seq=2,
        title="验证码错误",
        block_id="B2",
        source_quote="验证码错误时提示验证码错误。",
        business_rules=[],
        uncertainties=[],
    )


def _case(req_seq, req_title, case_seq=1):
    return {
        "seq": case_seq,
        "title": f"{req_title}用例",
        "preconditions": [],
        "steps": ["执行操作"],
        "expected_result": "符合预期",
        "priority": "P1",
        "case_type": "异常",
        "risk_points": [],
        "requirement_seq": req_seq,
        "requirement_title": req_title,
    }


def test_batching_splits_merges_and_renumbers(monkeypatch):
    """BATCH_SIZE=1 时逐需求分批调用，合并后全局重排 seq，覆盖完整。"""
    monkeypatch.setattr("app.case_generator.BATCH_SIZE", 1)
    req = GenerateCasesRequest(version_id=1, requirements=[REQ, _second_req()], test_skill=SKILL)
    llm = FakeLlm([
        json.dumps({"cases": [_case(1, "登录失败提示")]}, ensure_ascii=False),
        json.dumps({"cases": [_case(2, "验证码错误")]}, ensure_ascii=False),
    ])

    resp = run_generate_cases(req, llm)

    assert llm.calls == 2
    assert [c.seq for c in resp.cases] == [1, 2]  # 各批 seq 均从 1 起，合并后全局连续
    assert {c.requirement_seq for c in resp.cases} == {1, 2}


def test_batch_failure_localized(monkeypatch):
    """单批次耗尽即整体失败，错误带批次需求定位，后续批次不再发起。"""
    monkeypatch.setattr("app.case_generator.BATCH_SIZE", 1)
    req = GenerateCasesRequest(version_id=1, requirements=[REQ, _second_req()], test_skill=SKILL)
    llm = FakeLlm(["坏输出"])

    with pytest.raises(CaseGenerationError, match=r"需求 \[1\]"):
        run_generate_cases(req, llm)

    assert llm.calls == 3  # 第一批 3 次尝试耗尽（脚本重复末位响应），第二批未发起
