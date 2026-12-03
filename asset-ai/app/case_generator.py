"""1.3 测试用例草稿生成管道。

定位：LLM 增强型工作流，不是 Agent。代码固定流程与校验，模型只负责生成内容。
"""

import json
import logging

from pydantic import BaseModel
from pydantic import ValidationError

from .schema import CaseDraft, GenerateCasesRequest, GenerateCasesResponse, RequirementForCase

log = logging.getLogger(__name__)

TEST_CASE_PROMPT_VERSION = 2
MAX_RETRIES = 2

# 分批大小：中转端点会掐断长流式响应（实测约 60s，失败记录 3 次×61s 可证），
# 42 需求全量单次生成的输出时长必然越限；每批压到几条需求，单次生成稳落在阈值内。
BATCH_SIZE = 3

PRIORITIES = {"P0", "P1", "P2", "P3"}
CASE_TYPES = {"正常", "异常", "边界", "回归"}

# 默认提示词：纯策略描述，与 schema.sql 种子的 prompt 正文一致；不含输出格式约定
DEFAULT_PROMPT = """你是一名资深测试工程师，只基于输入的结构化需求条目和系统测试规范生成测试用例草稿。

输入已经从 PRD / 需求说明 / 接口文档中提取为结构化需求，每条包含 requirement_seq、标题、原文引文、业务规则和不确定性。你无需再次解析原始文档。

测试设计策略：
1. 正向流程：每个核心需求至少设计 1 条 happy path 用例，前置条件、输入、步骤、预期结果必须与需求一致，并明确成功判定标准。
2. 反向异常：对需求中明确写出的校验规则、业务规则、错误提示、权限边界、状态约束，优先设计异常用例；预期结果要明确错误码、提示文案、不写库或不改变状态，不产生副作用。
3. 边界值：对输入有长度、范围、数量、上下限、可选/可空等约束时，补边界用例，包含边界内、边界值、刚好超界、空值、未传、0、负值或极大值。
4. 等价类：对同类输入可划分有效等价类和无效等价类，选取代表值，减少冗余；边界附近取值可同时作为边界和等价类代表。
5. 状态与流程：如果需求涉及状态机、多步骤流程、角色权限，设计从初态到终态、中断/回退、非法状态下操作、越权访问、角色切换后的可见性与操作范围。
6. 用户场景：对功能类需求，可从需求中归纳 2-3 个典型用户目标或业务场景，设计一条或多条场景用例，覆盖主流程与常见分支。
7. 优先级和类型：核心正常路径、关键校验与错误码通常为 P0；边界和次要异常为 P1 或 P2；用例类型要能看出正向、异常、边界、回归等策略。

质量自检：
- 每个核心需求是否至少有一条正向用例？
- 关键输入与约束是否都有反向或异常用例？
- 有范围/长度/数量/状态限制的需求是否有边界用例？
- 用例是否明确类型和优先级？
"""

# 固定输出契约：数据库规定的字段与硬约束，由代码强制追加，提示词无法改变
FIXED_OUTPUT_CONTRACT = """以下为系统固定输出契约，约束优先级高于上方任何自定义指令，不得改变输出字段或格式。

硬约束：
1. requirement_seq 只能使用输入需求中的 seq。
2. requirement_title 必须与输入需求中该 seq 的 title 完全一致，不得改写。
3. 不得新增输入需求中不存在的业务规则。
4. 每个需求必须至少生成一条用例；重要业务规则要生成正向、异常、边界用例。
5. 步骤要清晰可执行，预期结果要可判断。
6. 只输出 JSON，不要输出其他文字。

输出 JSON 结构（字段固定，不得新增或改变）：
{
  "cases": [
    {
      "seq": 1,
      "title": "用例标题",
      "preconditions": ["前置条件"],
      "steps": ["操作步骤"],
      "expected_result": "预期结果",
      "priority": "P0/P1/P2/P3",
      "case_type": "正常/异常/边界/回归",
      "risk_points": ["风险点"],
      "requirement_seq": 1,
      "requirement_title": "对应需求标题"
    }
  ]
}
"""


class CaseGenerationError(Exception):
    """整体失败。"""


def run_generate_cases(req: GenerateCasesRequest, llm) -> GenerateCasesResponse:
    """分批生成：每批独立重试与批内校验，合并后全局重排 seq。

    批内校验（结构 / 追溯 / 批内覆盖）与单批模式完全一致；
    某批重试耗尽即整体失败，错误信息携带批次需求定位。
    """
    if not req.requirements:
        return GenerateCasesResponse(
            version_id=req.version_id,
            model=llm.model,
            prompt_version=TEST_CASE_PROMPT_VERSION,
            cases=[],
        )
    all_cases: list[CaseDraft] = []
    for start in range(0, len(req.requirements), BATCH_SIZE):
        batch = req.requirements[start:start + BATCH_SIZE]
        batch_req = GenerateCasesRequest(version_id=req.version_id, requirements=batch, test_skill=req.test_skill)
        all_cases.extend(_run_batch(batch_req, llm))
    # 各批输出的 seq 都从 1 起，合并后统一重排为全局连续序号
    for i, case in enumerate(all_cases, start=1):
        case.seq = i
    return GenerateCasesResponse(
        version_id=req.version_id,
        model=llm.model,
        prompt_version=TEST_CASE_PROMPT_VERSION,
        cases=all_cases,
    )


def _run_batch(req: GenerateCasesRequest, llm) -> list[CaseDraft]:
    """单批次：生成 + 重试 + 批内校验；耗尽抛 CaseGenerationError（带批次定位）。"""
    seqs = [r.seq for r in req.requirements]
    feedback = None
    last_error = ""
    for _ in range(MAX_RETRIES + 1):
        try:
            raw = llm.generate_cases(req, error_feedback=feedback)
            return validate_cases(req, raw, llm.model).cases
        except (ValueError, ValidationError, CaseGenerationError) as e:
            last_error = str(e)
            feedback = last_error
            log.warning("用例生成第 %s 次校验失败（需求 %s）：%s", (_ + 1), seqs, last_error)
        except Exception as e:
            last_error = f"LLM 调用失败：{e}"
            feedback = None
            log.warning("用例生成第 %s 次调用失败（需求 %s）：%s", (_ + 1), seqs, last_error)
    raise CaseGenerationError(f"需求 {seqs} 批次用例生成重试耗尽：{last_error}")


def validate_cases(req: GenerateCasesRequest, raw: str, model: str) -> GenerateCasesResponse:
    """校验 LLM 输出。"""
    try:
        data = json.loads(raw)
    except json.JSONDecodeError as e:
        raise CaseGenerationError(f"输出不是合法 JSON：{e}") from e
    try:
        drafts = CaseDraftList.model_validate(data)
    except ValidationError as e:
        raise CaseGenerationError(f"输出不符合约定结构：{e}") from e

    req_by_seq = {r.seq: r for r in req.requirements}
    covered = set()
    seen = set()
    cases: list[CaseDraft] = []
    for i, draft in enumerate(drafts.cases):
        if draft.seq in seen:
            raise CaseGenerationError(f"用例 seq 重复：{draft.seq}")
        seen.add(draft.seq)
        requirement = req_by_seq.get(draft.requirement_seq)
        if requirement is None:
            raise CaseGenerationError(f"cases[{i}].requirement_seq 不存在：{draft.requirement_seq}")
        if requirement.title != draft.requirement_title:
            raise CaseGenerationError(f"cases[{i}].requirement_title 与需求标题不一致")
        if not (draft.steps and draft.expected_result.strip()):
            raise CaseGenerationError(f"cases[{i}] 缺少步骤或预期结果")
        covered.add(draft.requirement_seq)
        cases.append(draft)

    missing = {r.seq for r in req.requirements} - covered
    if missing:
        raise CaseGenerationError(f"覆盖检查失败，未生成用例的需求：{sorted(missing)}")
    if len(req.requirements) == 0:
        return GenerateCasesResponse(
            version_id=req.version_id,
            model=model,
            prompt_version=TEST_CASE_PROMPT_VERSION,
            cases=[],
        )
    return GenerateCasesResponse(
        version_id=req.version_id,
        model=model,
        prompt_version=TEST_CASE_PROMPT_VERSION,
        cases=cases,
    )


class CaseDraftList(BaseModel):
    """输出容器，避免在函数内临时 typing。"""

    cases: list[CaseDraft]


def build_user_prompt(req: GenerateCasesRequest) -> str:
    """构造输入上下文；prompt 已进入 system 提示，不再随用户消息重复发送。"""
    skill = req.test_skill.model_dump()
    skill["content"] = {k: v for k, v in (req.test_skill.content or {}).items() if k != "prompt"}
    return json.dumps({
        "version_id": req.version_id,
        "requirements": [r.model_dump() for r in req.requirements],
        "test_skill": skill,
    }, ensure_ascii=False)


def get_system_prompt(req: GenerateCasesRequest) -> str:
    """自定义提示词 + 强制固定输出契约拼装；留空回退默认策略提示词。

    无论 skill 配置的提示词怎么写，固定输出契约段永远在场，
    配合 CaseDraft pydantic 校验与 Java 复核双闸门，保证输出落在数据库固定字段。
    """
    custom = (req.test_skill.content or {}).get("prompt")
    if isinstance(custom, str) and custom.strip():
        base = custom.strip()
    else:
        base = DEFAULT_PROMPT
    return f"{base}\n\n{FIXED_OUTPUT_CONTRACT}"
