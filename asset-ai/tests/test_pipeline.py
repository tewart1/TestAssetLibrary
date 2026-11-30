"""管道单测：mock LLM，验证三道闸门与重试 / 整体失败路径。"""

import json

import pytest

from app.chunker import Block
from app.pipeline import ExtractionError, run_pipeline, validate_block_output

BLOCK = Block(block_id="B1", line_start=1, line_end=3,
              text="## 登录\n\n用户名或密码错误时提示「账号或密码错误」。",
              heading_path=["登录"])


def _ok_json(quote="用户名或密码错误时提示「账号或密码错误」。"):
    """构造合法的单块提取输出；quote 可替换以制造引文校验失败样本。"""
    return json.dumps({
        "disposition": "requirement",
        "requirements": [{
            "title": "登录失败提示",
            "quote": quote,
            "business_rules": ["用户名或密码错误时提示「账号或密码错误」"],
            "uncertainties": [{"type": "MISSING", "description": "缺少明确约束条件",
                               "quote": "用户名或密码错误时提示「账号或密码错误」。"}],
        }],
    }, ensure_ascii=False)


class FakeLlm:
    """按脚本逐次返回；记录调用次数与是否携带错误反馈。"""

    model = "fake-model"

    def __init__(self, responses):
        """responses 为按次返回的脚本；末项重复使用，元素可为异常模拟网络失败。"""
        self.responses = list(responses)
        self.calls = 0
        self.feedbacks = []

    def extract_block(self, block, error_feedback=None):
        """记录调用次数与反馈内容，按脚本返回下一项。"""
        self.feedbacks.append(error_feedback)
        resp = self.responses[min(self.calls, len(self.responses) - 1)]
        self.calls += 1
        if isinstance(resp, Exception):
            raise resp
        return resp


# ---- 闸门 1：schema ----

def test_invalid_json_rejected():
    """闸门 1：非 JSON 输出被拒绝。"""
    with pytest.raises(ValueError, match="合法 JSON"):
        validate_block_output("不是JSON", BLOCK)


def test_schema_violation_rejected():
    """闸门 1：disposition 枚举非法被拒绝。"""
    with pytest.raises(ValueError, match="约定结构"):
        validate_block_output('{"disposition": "unknown"}', BLOCK)


def test_disposition_consistency():
    """闸门 1：disposition 与 requirements 空 / 非空必须一致。"""
    with pytest.raises(ValueError, match="requirements 为空"):
        validate_block_output('{"disposition":"requirement","requirements":[]}', BLOCK)
    with pytest.raises(ValueError, match="requirements 非空"):
        raw = json.loads(_ok_json())
        raw["disposition"] = "non_requirement"
        validate_block_output(json.dumps(raw, ensure_ascii=False), BLOCK)


# ---- 闸门 2：引文子串 ----

def test_fabricated_quote_rejected():
    """闸门 2：编造的需求引文（非块内容子串）被拒绝。"""
    with pytest.raises(ValueError, match="逐字子串"):
        validate_block_output(_ok_json(quote="模型编造的引文"), BLOCK)


def test_fabricated_uncertainty_quote_rejected():
    """闸门 2：不确定性的原文依据同样必须逐字可查。"""
    raw = json.loads(_ok_json())
    raw["requirements"][0]["uncertainties"][0]["quote"] = "编造的依据"
    with pytest.raises(ValueError, match="逐字子串"):
        validate_block_output(json.dumps(raw, ensure_ascii=False), BLOCK)


ESCAPED_BLOCK = Block(block_id="B2", line_start=1, line_end=3,
                      text="## 码段规则\n\n各段位数：标识(4)\\|批次(7)\\|序列(10)。",
                      heading_path=["码段规则"])


def _escaped_ok_json(quote="标识(4)|批次(7)|序列(10)"):
    """块内含 Markdown 转义 \\|，模型输出的引文不带反斜杠的合法样本。"""
    return json.dumps({
        "disposition": "requirement",
        "requirements": [{
            "title": "码段结构",
            "quote": quote,
            "business_rules": [],
            "uncertainties": [],
        }],
    }, ensure_ascii=False)


def test_escaped_pipe_quote_accepted_as_equivalent():
    """闸门 2：Markdown 转义等价宽限——块内 \\|、引文 |，仍判为忠实引用。"""
    result = validate_block_output(_escaped_ok_json(), ESCAPED_BLOCK)
    assert len(result.requirements) == 1


def test_fabricated_quote_still_rejected_after_unescape():
    """闸门 2：等价宽限不放过编造——解包转义后仍非子串则拒绝。"""
    with pytest.raises(ValueError, match="逐字子串"):
        validate_block_output(_escaped_ok_json(quote="标识(4)|批次(99)"), ESCAPED_BLOCK)


FORMATTED_BLOCK = Block(block_id="B3", line_start=1, line_end=3,
                        text="## 条码采集\n\n*   **错误扫码校验**：校验“包装类型”与扫码字段是否一致。",
                        heading_path=["条码采集"])


def _formatted_ok_json(quote="错误扫码校验：校验“包装类型”与扫码字段是否一致。"):
    """钉钉导出风格：列表符 + 加粗标记包着校验项，模型引文丢掉标记的合法样本。"""
    return json.dumps({
        "disposition": "requirement",
        "requirements": [{
            "title": "错误扫码校验",
            "quote": quote,
            "business_rules": [],
            "uncertainties": [],
        }],
    }, ensure_ascii=False)


def test_inline_formatting_quote_accepted():
    """闸门 2：块侧去格式等价——块内 `*   **项**：描述`，引文丢标记仍判为忠实引用。"""
    result = validate_block_output(_formatted_ok_json(), FORMATTED_BLOCK)
    assert len(result.requirements) == 1


def test_fabricated_quote_rejected_after_format_strip():
    """闸门 2：去格式等价不放过编造——改了内容一个字照样拒绝。"""
    with pytest.raises(ValueError, match="逐字子串"):
        validate_block_output(
            _formatted_ok_json(quote="错误扫码校验：校验“包装类型”与扫码字段是否不一致。"),
            FORMATTED_BLOCK)


# ---- 重试与整体失败 ----

def test_retry_with_feedback_then_success():
    """首次校验失败后携带错误反馈重试成功；定位与 seq 由代码回填。"""
    llm = FakeLlm(["坏输出", _ok_json()])
    resp = run_pipeline(1, BLOCK.text, "md", llm)
    assert llm.calls == 2
    assert llm.feedbacks[0] is None
    assert llm.feedbacks[1]  # 第二次携带校验错误反馈
    assert len(resp.requirements) == 1
    r = resp.requirements[0]
    assert (r.block_id, r.line_start, r.line_end, r.seq) == ("B1", 1, 3, 1)
    assert r.heading_path == ["登录"]


def test_retry_exhausted_whole_failed():
    """重试耗尽（1 + 2 次）整体失败，不返回半份结果。"""
    llm = FakeLlm([_ok_json(quote="编造引文")])
    with pytest.raises(ExtractionError, match="重试耗尽"):
        run_pipeline(1, BLOCK.text, "md", llm)
    assert llm.calls == 3  # 1 次 + 2 次重试


def test_network_error_counts_as_retry():
    """网络异常同样计入重试，恢复后可成功。"""
    llm = FakeLlm([RuntimeError("connection reset"), _ok_json()])
    resp = run_pipeline(1, BLOCK.text, "md", llm)
    assert llm.calls == 2
    assert len(resp.requirements) == 1


def test_multi_block_seq_and_non_requirement():
    """多块文档：背景块标记 non_requirement，seq 只对需求条目连续编号。"""
    text = "这是一段背景说明。\n\n## 规则\n\n上传文件不得超过 20MB。"
    responses = [
        '{"disposition":"non_requirement","requirements":[]}',
        json.dumps({"disposition": "requirement", "requirements": [{
            "title": "大小上限", "quote": "上传文件不得超过 20MB。",
            "business_rules": ["上传文件不得超过 20MB"],
            "uncertainties": [],
        }]}, ensure_ascii=False),
    ]
    llm = FakeLlm(responses)
    resp = run_pipeline(7, text, "md", llm)
    assert resp.version_id == 7
    assert len(resp.blocks) == 2
    assert len(resp.requirements) == 1
    assert resp.requirements[0].block_id == "B2"
    assert resp.requirements[0].seq == 1


def test_empty_document_no_llm_calls():
    """空白文档零块零调用，直接返回空结果。"""
    llm = FakeLlm(["不应被调用"])
    resp = run_pipeline(1, "  \n", "md", llm)
    assert llm.calls == 0
    assert resp.requirements == []
