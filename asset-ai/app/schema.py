"""跨进程契约模型。与 Java 复核侧共享，字段改动视为破坏性变更。"""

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
    acceptance_criteria: list[str] = Field(default_factory=list)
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
    acceptance_criteria: list[str]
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
