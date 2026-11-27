"""跨进程契约模型。与 Java 复核侧共享，字段改动视为破坏性变更。"""

from typing import Literal

from pydantic import BaseModel, Field

UncertaintyType = Literal["MISSING", "AMBIGUOUS", "CONFLICT"]


class Uncertainty(BaseModel):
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
    block_id: str
    heading_path: list[str]
    line_start: int
    line_end: int
    text: str


class ExtractResponse(BaseModel):
    version_id: int
    model: str
    prompt_version: int
    blocks: list[BlockOut]
    requirements: list[RequirementOut]
