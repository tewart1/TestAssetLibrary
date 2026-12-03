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
