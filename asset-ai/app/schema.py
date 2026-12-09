"""
跨进程契约模型
| 模型                                              | 守的边界            | 作用 |
|--------------------------------------------------|-------------------|---------------------------------------------------------------------------|
| ExtractRequest                                   | Java → Python 入口 | 请求体必须有 version_id / file_type / text，缺了或类型不对，FastAPI 直接拒收 |
| BlockExtraction / RequirementDraft / Uncertainty | LLM → 代码         | 模型输出的 JSON 必须长这样才算合法——这就是三道闸门里的第一道 |
| RequirementOut / BlockOut / ExtractResponse      | Python → Java 出口 | 返回体结构固定，Java 侧的 AiRequirement 等 DTO 与它一一对应 |

"""

from typing import Literal

from pydantic import BaseModel, Field

UncertaintyType = Literal["MISSING", "AMBIGUOUS", "CONFLICT"]


class Uncertainty(BaseModel):
    """不确定性条目：缺失 / 模糊 / 冲突，必须附原文依据。"""

    type: UncertaintyType
    description: str
    quote: str  # 原文依据，必须是块内容子串


class RequirementDraft(BaseModel):
    """LLM 单块输出中的需求条目；定位字段不在其中——由代码回填。"""

    title: str
    quote: str
    business_rules: list[str] = Field(default_factory=list)
    uncertainties: list[Uncertainty] = Field(default_factory=list)


class BlockExtraction(BaseModel):
    """单块提取结果。disposition 显式表达块的归宿，覆盖率闸门据此检查。"""

    disposition: Literal["requirement", "non_requirement"]
    requirements: list[RequirementDraft] = Field(default_factory=list)


class ExtractRequest(BaseModel):
    """POST /extract 入参：纯文本由 Java 解析后传入，Python 不接触 TOS。"""

    version_id: int
    file_type: str
    text: str


class RequirementOut(BaseModel):
    """落库形态：Draft + 代码回填的定位与版本内序号。"""

    seq: int
    title: str
    block_id: str
    heading_path: list[str]
    line_start: int
    line_end: int
    source_quote: str
    business_rules: list[str]
    uncertainties: list[Uncertainty]


class BlockOut(BaseModel):
    """返回给 Java 的切块形态，供其按行号逐字回放复核。"""

    block_id: str
    heading_path: list[str]
    line_start: int
    line_end: int
    text: str


class ExtractResponse(BaseModel):
    """POST /extract 成功返回体：块清单 + 需求条目 + 模型 / 提示词版本观测值。"""

    version_id: int
    model: str
    prompt_version: int
    blocks: list[BlockOut]
    requirements: list[RequirementOut]


class RequirementForCase(BaseModel):
    """用例生成输入：Java 已落库需求条目的最小契约。"""

    seq: int
    title: str
    block_id: str
    source_quote: str
    business_rules: list[str] = Field(default_factory=list)
    uncertainties: list[Uncertainty] = Field(default_factory=list)


class CaseTestSkill(BaseModel):
    """用例生成输入：测试规范固定结构。"""

    name: str
    version_no: int
    content: dict


class GenerateCasesRequest(BaseModel):
    """POST /generate-cases 入参。"""

    version_id: int
    requirements: list[RequirementForCase]
    test_skill: CaseTestSkill


class CaseDraft(BaseModel):
    """单条测试用例草稿输出。"""

    seq: int
    title: str
    preconditions: list[str] = Field(default_factory=list)
    steps: list[str] = Field(default_factory=list)
    expected_result: str
    priority: Literal["P0", "P1", "P2", "P3"]
    case_type: Literal["正常", "异常", "边界", "回归"]
    risk_points: list[str] = Field(default_factory=list)
    requirement_seq: int
    requirement_title: str


class GenerateCasesResponse(BaseModel):
    """POST /generate-cases 成功返回体。"""

    version_id: int
    model: str
    prompt_version: int
    cases: list[CaseDraft]


class ReviewRequirement(BaseModel):
    """评审输入：Java 已落库需求条目的最小契约（定位等额外字段会被忽略）。"""

    seq: int
    title: str
    block_id: str
    source_quote: str
    business_rules: list[str] = Field(default_factory=list)
    uncertainties: list[Uncertainty] = Field(default_factory=list)


class ReviewCase(BaseModel):
    """评审输入：Java 已落库用例草稿的最小契约（不含时间字段）。"""

    seq: int
    title: str
    preconditions: list[str] = Field(default_factory=list)
    steps: list[str] = Field(default_factory=list)
    expected_result: str
    priority: Literal["P0", "P1", "P2", "P3"]
    case_type: Literal["正常", "异常", "边界", "回归"]
    risk_points: list[str] = Field(default_factory=list)
    requirement_seq: int
    requirement_title: str


class ReviewCasesRequest(BaseModel):
    """POST /review-cases 入参：文本由 Java 从 TOS 取原件解析后传入，Python 无状态。"""

    version_id: int
    file_type: str
    text: str
    requirements: list[ReviewRequirement]
    cases: list[ReviewCase]


class ReviewFinding(BaseModel):
    """评审问题项：必须指向真实用例或需求（二选一），证据必须是逐字子串。"""

    requirement_seq: int | None = None
    case_seq: int | None = None
    issue_type: Literal[
        "NO_TRACE", "STEP_NOT_EXECUTABLE", "EXPECTED_NOT_VERIFIABLE",
        "DUPLICATED", "PRIORITY_SUSPECT", "RISK_MISSING", "COVERAGE_GAP",
    ]
    severity: Literal["HIGH", "MEDIUM", "LOW"]
    evidence_quote: str
    suggestion: str


class ReviewCoverage(BaseModel):
    """单需求覆盖情况：用例序号、类型分布与缺口说明。"""

    requirement_seq: int
    case_seqs: list[int] = Field(default_factory=list)
    case_types: list[str] = Field(default_factory=list)
    gap: str | None = None


class ReviewUncertaintyRisk(BaseModel):
    """风险项：只能来自需求条目已有的不确定性，模型只做关联与解读。"""

    requirement_seq: int
    type: UncertaintyType
    quote: str
    affected_case_seqs: list[int] = Field(default_factory=list)


class ReviewReport(BaseModel):
    """final_report 主体：结论 / 覆盖 / 问题 / 风险 / 未检查项。"""

    overall: Literal["PASS", "PASS_WITH_CONCERNS", "NEEDS_REWORK"]
    coverage: list[ReviewCoverage]
    findings: list[ReviewFinding] = Field(default_factory=list)
    uncertainty_risks: list[ReviewUncertaintyRisk] = Field(default_factory=list)
    unchecked_items: list[str] = Field(default_factory=list)


class ReviewCasesResponse(BaseModel):
    """POST /review-cases 成功返回体；tool_step_count 为 Agent 观测值。"""

    version_id: int
    model: str
    prompt_version: int
    tool_step_count: int
    report: ReviewReport
