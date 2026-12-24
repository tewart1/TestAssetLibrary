"""1.4 评审 Agent：自主规划检查路径 + 工具调用 + 程序闸门。

定位：真 Agent。与 1.2/1.3 的固定管道不同，「评一份用例集好不好」没有固定流程——
查什么、查多深、先查哪条取决于数据本身，由模型自主决定；代码只提供工具与缰绳。

| 缰绳                | 防什么                                     | 实现位置        |
|-------------------|-------------------------------------------|----------------|
| 步数 / 轮次上限      | 发散：无限取证不收敛、无限重写报告            | run_review_cases |
| 报告 Schema        | 输出形状不合法（非 JSON、缺字段、枚举错）      | validate_report 前半段 |
| 引用存在性          | 幻觉批评：报告指向不存在的用例 / 需求          | validate_report 中段 |
| 证据子串            | 编造依据：evidence_quote 不是对应用例/原文子串 | validate_report 后段 |
| 覆盖完整性          | 静默漏评：coverage 必须逐条覆盖全部需求       | validate_report 末段 |
| 风险来源约束        | 模型自造风险：uncertainty_risks 只能来自已有不确定性 | validate_report |

Agent 循环每轮输出一个 JSON：{"tool": ..., "args": ...}（取证）或 {"final_report": ...}（交卷）。
单轮输出小（工具调用 + 增量结论），天然规避中转端点对长生成的掐流（见 case_generator 分批备注）。
"""

import json
import logging

from pydantic import ValidationError

from .chunker import Block, chunk
from .extractor import LlmClient
from .pipeline import _quote_supported
from .schema import ReviewCasesRequest, ReviewCasesResponse, ReviewReport

log = logging.getLogger(__name__)

# 提示词版本冻结记录；改动视为破坏性变更（与 normalizer_version 同一方法论）
# v2：闸门反馈带出正确引文（实测不够：temperature=0 下模型仍 13 轮修不好）
# v3：uncertainty_risks.quote 改为程序规范化——权威值由 (requirement_seq, type) 唯一确定，
# 不再退回模型自纠；防幻觉硬闸门（风险来源必须匹配已有不确定性）保留不变
REVIEW_PROMPT_VERSION = 3

MAX_TOOL_STEPS = 20  # 工具调用步数上限：防取证发散（35+ 条用例逐项核对约 15 步起步）
MAX_TURNS = 35       # 总轮次上限：工具步数 + 协议纠错 + 报告重试的总闸
MAX_LLM_RETRIES = 2  # 单轮网络错误重试

REVIEW_SYSTEM_PROMPT = """你是测试用例评审员。输入是一份文档版本的需求条目摘要与测试用例草稿摘要，\
你的任务是产出一份结构化评审报告，供人工审核参考。

可调用工具取证（只读，不修改任何数据）：
- list_requirements：{"uncertainty_type": "MISSING/AMBIGUOUS/CONFLICT"}（可选）列出需求摘要
- get_requirement：{"seq": 1} 查单条需求全文（含业务规则与不确定性）
- get_block_text：{"block_id": "B1"} 查需求来源原文块（核对用例与原文是否一致）
- find_cases：{"requirement_seq": 1} / {"case_type": "异常"} / {"keyword": "xx"}（均可选）检索用例
- get_case：{"seq": 1} 查单条用例全文

每一轮只输出一个 JSON 对象，两种形态之一：
1. 需要取证：{"tool": "工具名", "args": {...}}
2. 评审完成：{"final_report": {...}}

评审目标（自主决定检查顺序与深度，优先高风险项）：
1. 覆盖：每个需求都有用例吗？类型分布合理吗（正向 / 异常 / 边界）？
2. 追溯与一致：用例的前置条件、步骤、预期结果与需求原文、业务规则一致吗？
3. 质量：步骤可执行吗？预期结果可验证吗？有重复用例吗？优先级恰当吗？
4. 风险：需求中的不确定性（MISSING / AMBIGUOUS / CONFLICT）影响哪些用例？\
全部梳理进 uncertainty_risks，不得遗漏、不得新增。

final_report 硬约束（程序校验，违反会被退回）：
1. coverage 必须恰好覆盖输入中的每个需求，每需求一条。
2. findings 每条必须且只能提供 case_seq 或 requirement_seq 之一，且必须真实存在；
   evidence_quote 必须是对应用例文本或需求来源块原文的逐字连续子串，禁止改写或编造。
3. uncertainty_risks 只能来自需求条目已有的不确定性（requirement_seq + type 必须能对上）；\
quote 填该不确定性的 quote 字段内容（引用展示用，与原文不一致时以原文为准）。
4. 证据不足的检查项写进 unchecked_items 并说明原因，不要猜。
5. 只输出 JSON。

final_report 结构：
{
  "overall": "PASS 或 PASS_WITH_CONCERNS 或 NEEDS_REWORK",
  "coverage": [
    {"requirement_seq": 1, "case_seqs": [1, 2], "case_types": ["异常", "边界"], "gap": "缺少正向用例"}
  ],
  "findings": [
    {"case_seq": 1, "issue_type": "EXPECTED_NOT_VERIFIABLE", "severity": "HIGH",
     "evidence_quote": "从用例文本或需求原文块逐字引用", "suggestion": "修改建议"}
  ],
  "uncertainty_risks": [
    {"requirement_seq": 1, "type": "AMBIGUOUS", "quote": "原文引文", "affected_case_seqs": [1]}
  ],
  "unchecked_items": ["未能检查的项与原因"]
}
issue_type 取值：NO_TRACE / STEP_NOT_EXECUTABLE / EXPECTED_NOT_VERIFIABLE / DUPLICATED / \
PRIORITY_SUSPECT / RISK_MISSING / COVERAGE_GAP"""

PROTOCOL_ERROR_FEEDBACK = (
    "上一轮输出不符合协议：既不是 {\"tool\": ..., \"args\": ...} 也不是 {\"final_report\": ...}。"
    "请重新输出一个合法 JSON 对象。"
)


class ReviewError(Exception):
    """整体失败。message 面向 Java 侧执行记录。"""


class ReviewContext:
    """评审上下文：需求、用例与原文块（由 chunk 对传入文本确定性重切，与提取侧同一契约）。"""

    def __init__(self, req: ReviewCasesRequest, blocks: list[Block]):
        self.requirements = {r.seq: r for r in req.requirements}
        self.cases = {c.seq: c for c in req.cases}
        self.blocks = {b.block_id: b for b in blocks}

    def execute(self, tool: str, args: dict) -> str:
        """执行工具调用，返回 JSON 字符串。未知工具 / 非法参数返回错误说明而非抛异常——
        让模型自己纠错，是 Agent 循环与固定管道重试语义的差异点。"""
        try:
            if tool == "list_requirements":
                return self._list_requirements(args)
            if tool == "get_requirement":
                return self._get_requirement(args)
            if tool == "get_block_text":
                return self._get_block_text(args)
            if tool == "find_cases":
                return self._find_cases(args)
            if tool == "get_case":
                return self._get_case(args)
            return json.dumps({"error": f"未知工具：{tool}，可用工具见系统提示"}, ensure_ascii=False)
        except (KeyError, TypeError, ValueError) as e:
            return json.dumps({"error": f"工具参数非法：{e}"}, ensure_ascii=False)

    def _list_requirements(self, args: dict) -> str:
        uncertainty_type = args.get("uncertainty_type")
        items = []
        for seq in sorted(self.requirements):
            req = self.requirements[seq]
            types = [u.type for u in req.uncertainties]
            if uncertainty_type and uncertainty_type not in types:
                continue
            items.append({
                "seq": req.seq, "title": req.title, "block_id": req.block_id,
                "uncertainty_types": types, "case_count": sum(
                    1 for c in self.cases.values() if c.requirement_seq == req.seq),
            })
        return json.dumps({"requirements": items}, ensure_ascii=False)

    def _get_requirement(self, args: dict) -> str:
        req = self.requirements[self._as_int(args, "seq")]
        return json.dumps(req.model_dump(), ensure_ascii=False)

    def _get_block_text(self, args: dict) -> str:
        block = self.blocks[args["block_id"]]
        return json.dumps({
            "block_id": block.block_id, "heading_path": block.heading_path,
            "line_start": block.line_start, "line_end": block.line_end, "text": block.text,
        }, ensure_ascii=False)

    def _find_cases(self, args: dict) -> str:
        requirement_seq = args.get("requirement_seq")
        case_type = args.get("case_type")
        keyword = args.get("keyword")
        items = []
        for seq in sorted(self.cases):
            c = self.cases[seq]
            if requirement_seq is not None and c.requirement_seq != requirement_seq:
                continue
            if case_type and c.case_type != case_type:
                continue
            if keyword and keyword not in c.title and not any(
                    keyword in s for s in c.steps) and keyword not in c.expected_result:
                continue
            items.append({
                "seq": c.seq, "title": c.title, "priority": c.priority,
                "case_type": c.case_type, "requirement_seq": c.requirement_seq,
            })
        return json.dumps({"cases": items}, ensure_ascii=False)

    def _get_case(self, args: dict) -> str:
        return json.dumps(self.cases[self._as_int(args, "seq")].model_dump(), ensure_ascii=False)

    @staticmethod
    def _as_int(args: dict, key: str) -> int:
        value = args[key]
        if isinstance(value, bool) or not isinstance(value, int):
            return int(str(value))
        return value


def run_review_cases(req: ReviewCasesRequest, llm: LlmClient) -> ReviewCasesResponse:
    """Agent 主循环：初始化上下文 → 多轮「取证 / 交卷」→ 闸门校验 → 组装返回。

    任何轮次的输出不合规都以对话反馈退回模型自纠，总轮次由 MAX_TURNS 硬性收口；
    耗尽即整体失败（ReviewError → 422），不产出半份报告。
    """
    blocks = chunk(req.text, req.file_type)
    ctx = ReviewContext(req, blocks)

    # 前置契约校验：需求的 block_id 必须能在切块结果中找到。
    # 它检查 Java 传来的需求条目所引用的 block_id，是否都能在 Python 用同一份文本重新切块后的结果中找到
    missing_blocks = sorted({r.block_id for r in req.requirements} - set(ctx.blocks))
    if missing_blocks:
        raise ReviewError(f"需求引用的块在文本中不存在：{missing_blocks}（文本与需求可能不同源）")

    # 构建user提示词
    messages: list[dict] = [{"role": "user", "content": build_user_prompt(req)}]

    tool_steps = 0
    over_limit = 0  # 步数达上限后仍请求工具的连续次数：劝退失败则升级为最后通牒
    # 循环调用
    for turn in range(MAX_TURNS):
        raw = _call_llm(llm, messages)
        messages.append({"role": "assistant", "content": raw})
        # 把 LLM 这一轮输出的原始字符串，解析成结构化的指令字典
        parsed = _parse_output(raw)
        # 诊断日志：逐轮记录模型输出与解析走向，供轮次耗尽等问题排查
        log.info("评审轮次 %d/%d versionId=%s toolSteps=%d 输出预览：%s",
                 turn + 1, MAX_TURNS, req.version_id, tool_steps, raw[:300])
        if parsed is None:
            log.warning("评审轮次 %d 协议解析失败，退回自纠", turn + 1)
            messages.append({"role": "user", "content": PROTOCOL_ERROR_FEEDBACK})
            continue
        if "tool" in parsed:
            if tool_steps >= MAX_TOOL_STEPS:
                log.warning("评审轮次 %d 工具步数已达上限仍请求工具：%s", turn + 1, parsed["tool"])
                over_limit += 1
                messages.append({
                    "role": "user",
                    "content": f"工具调用步数已达上限 {MAX_TOOL_STEPS}，此后不会再执行任何工具，"
                                + ("这是最后警告：下一轮必须且只能输出 final_report，否则整体评审失败。"
                                   if over_limit >= 2 else
                                   "请基于已获取的信息立即输出 final_report。"),
                })
                continue
            over_limit = 0
            tool_steps += 1
            # 选择工具执行
            result = ctx.execute(parsed["tool"], parsed.get("args") or {})
            messages.append({
                "role": "user",
                "content": f"工具结果（{parsed['tool']}）：\n{result}",
            })
            continue
        try:
            report = validate_report(parsed["final_report"], ctx)
        except (ValidationError, ValueError) as e:
            log.warning("评审轮次 %d final_report 未过闸门：%s", turn + 1, e)
            messages.append({
                "role": "user",
                "content": f"final_report 未通过程序校验，错误如下，请修正后重新输出完整 final_report：\n{e}",
            })
            continue
        log.info("评审完成 versionId=%s toolSteps=%s findings=%s overall=%s",
                 req.version_id, tool_steps, len(report.findings), report.overall)
        return ReviewCasesResponse(
            version_id=req.version_id,
            model=llm.model,
            prompt_version=REVIEW_PROMPT_VERSION,
            tool_step_count=tool_steps,
            report=report,
        )
    raise ReviewError(f"评审 Agent 轮次耗尽（{MAX_TURNS} 轮）未产出合规报告")


def _call_llm(llm: LlmClient, messages: list[dict]) -> str:
    """单轮调用，网络 / 端点错误重试（反馈只计次数不计内容——错误不属于模型输出）。"""
    last_error = ""
    for attempt in range(MAX_LLM_RETRIES + 1):
        try:
            return llm.chat(REVIEW_SYSTEM_PROMPT, messages)
        except Exception as e:
            last_error = f"LLM 调用失败：{e}"
            log.warning("评审第 %d 次调用失败：%s", attempt + 1, last_error)
    raise ReviewError(f"评审 Agent 单轮调用重试耗尽：{last_error}")


def _parse_output(raw: str) -> dict | None:
    """解析模型单轮输出；非法 JSON 或既非工具也非报告时返回 None（由循环退回自纠）。"""
    try:
        data = json.loads(raw)
    except json.JSONDecodeError:
        return None
    if not isinstance(data, dict):
        return None
    if "tool" in data:
        if not isinstance(data["tool"], str):
            return None
        return data
    if "final_report" in data:
        return data
    return None


def validate_report(data, ctx: ReviewContext) -> ReviewReport:
    """报告闸门：schema → 引用存在性 → 证据子串 → 覆盖完整性 → 风险来源。失败抛 ValueError / ValidationError。"""
    if not isinstance(data, dict):
        raise ValueError("final_report 必须是 JSON 对象")
    report = ReviewReport.model_validate(data)

    # 闸门：
    # 校验requirement_seq 必须真实存在于输入需求中（防幻觉需求）；
    # 同一需求不能出现两条 coverage（防重复计数）；
    # coverage 里引用的每个用例 seq 必须真实存在
    # 最后做集合差：输入需求集 - 已覆盖集 非空就失败，即不允许有任何需求没被评审
    covered: set[int] = set()
    for i, c in enumerate(report.coverage):
        if c.requirement_seq not in ctx.requirements:
            raise ValueError(f"coverage[{i}].requirement_seq 不存在：{c.requirement_seq}")
        if c.requirement_seq in covered:
            raise ValueError(f"coverage 中需求 {c.requirement_seq} 重复出现")
        covered.add(c.requirement_seq)
        for s in c.case_seqs:
            if s not in ctx.cases:
                raise ValueError(f"coverage 中用例 seq 不存在：{s}")
    missing = set(ctx.requirements) - covered
    if missing:
        raise ValueError(f"覆盖检查失败，未评审的需求：{sorted(missing)}")

    # 闸门：findings 引用存在性 + 证据子串
    for i, f in enumerate(report.findings):
        if (f.case_seq is None) == (f.requirement_seq is None):
            raise ValueError(f"findings[{i}] 必须且只能提供 case_seq 或 requirement_seq 之一")
        if f.case_seq is not None and f.case_seq not in ctx.cases:
            raise ValueError(f"findings[{i}].case_seq 不存在：{f.case_seq}")
        if f.requirement_seq is not None and f.requirement_seq not in ctx.requirements:
            raise ValueError(f"findings[{i}].requirement_seq 不存在：{f.requirement_seq}")
        if not _evidence_supported(f.evidence_quote, f, ctx):
            raise ValueError(
                f"findings[{i}].evidence_quote 不是对应用例文本 / 需求原文的逐字子串（禁止编造证据）")

    # 闸门：风险来源——只能来自需求条目已有的不确定性（requirement_seq + type 对得上）。
    # quote 为纯展示字段且权威值由 (requirement_seq, type) 唯一确定（1.2 提取时已过同一校验），
    # 不一致时程序直接规范化为权威引文，不再退回模型：temperature=0 下「给正确值也抄不对」
    # 已实证（同一退回重复 13 轮），而防幻觉的关键约束是来源匹配，不是抄写
    for i, r in enumerate(report.uncertainty_risks):
        req = ctx.requirements.get(r.requirement_seq)
        if req is None:
            raise ValueError(f"uncertainty_risks[{i}].requirement_seq 不存在：{r.requirement_seq}")
        matched = next((u for u in req.uncertainties if u.type == r.type), None)
        if matched is None:
            raise ValueError(
                f"uncertainty_risks[{i}] 的需求 {r.requirement_seq} 不存在类型为 {r.type} 的不确定性")
        block = ctx.blocks.get(req.block_id)
        if block is None or not _quote_supported(r.quote, block.text):
            if block is None or not _quote_supported(matched.quote, block.text):
                # 权威引文自身失配 → 输入数据与块文本不同源，属跨进程契约漂移，必须整体失败
                raise ValueError(
                    f"uncertainty_risks[{i}] 权威引文亦非需求来源块子串（数据疑似不同源）：{matched.quote}")
            log.info("评审风险引文规范化 requirement_seq=%s type=%s（模型输出与原文不一致）",
                     r.requirement_seq, r.type)
            report.uncertainty_risks[i] = r.model_copy(update={"quote": matched.quote})
        for s in r.affected_case_seqs:
            if s not in ctx.cases:
                raise ValueError(f"uncertainty_risks[{i}] 引用不存在的用例 seq：{s}")
    return report


def _evidence_supported(quote: str, finding, ctx: ReviewContext) -> bool:
    """证据闸门：指向用例 → 对用例全文逐字子串；指向需求 → 对来源块逐字子串（转义等价）。"""
    if not quote:
        return False
    if finding.case_seq is not None:
        case = ctx.cases[finding.case_seq]
        blob = "\n".join([case.title, *case.preconditions, *case.steps,
                          case.expected_result, *case.risk_points])
        return quote in blob
    req = ctx.requirements[finding.requirement_seq]
    block = ctx.blocks.get(req.block_id)
    return block is not None and _quote_supported(quote, block.text)


def build_user_prompt(req: ReviewCasesRequest) -> str:
    """初始上下文：只给摘要——细节由模型经工具自取，这是与固定管道一次性全量输入的本质差异。"""
    return json.dumps({
        "version_id": req.version_id,
        "requirements": [{
            "seq": r.seq, "title": r.title, "block_id": r.block_id,
            "uncertainty_types": [u.type for u in r.uncertainties],
        } for r in req.requirements],
        "cases": [{
            "seq": c.seq, "title": c.title, "requirement_seq": c.requirement_seq,
            "case_type": c.case_type, "priority": c.priority,
        } for c in req.cases],
        "instruction": "请开始评审：自主决定检查顺序，先取证后结论，完成后输出 final_report。",
    }, ensure_ascii=False)
