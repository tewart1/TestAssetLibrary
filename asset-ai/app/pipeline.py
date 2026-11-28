"""提取管道：切块 → 逐块提取 → 三道闸门 → 重试 → 整体成败。

失败语义：任何一块重试耗尽即整体 FAILED，不返回半份结果。

| 闸门        | 防什么                             | 实现位置 |
|-----------|------------------------------------|---------------------------------|
| 1 Schema | 输出形状不合法（非 JSON、缺字段、枚举错） | validate_block_output 前半段 |
| 2 引文子串 | 模型编造原文依据（幻觉）               | validate_block_output 后半段 |
| 3 覆盖率 | 静默漏掉整块需求                       | run_pipeline 末尾 |

"""

import json
import logging

from pydantic import ValidationError

from .chunker import Block, chunk
from .extractor import PROMPT_VERSION, LlmClient
from .schema import BlockExtraction, BlockOut, ExtractResponse, RequirementOut

log = logging.getLogger(__name__)

MAX_RETRIES = 2  # 每块重试上限（共 3 次尝试）


class ExtractionError(Exception):
    """整体失败。message 面向 Java 侧执行记录。"""


def validate_block_output(raw: str, block: Block) -> BlockExtraction:
    """闸门 1（schema）+ 闸门 2（引文子串 + disposition 一致性）。失败抛 ValueError。"""
    # 输出格式校验闸门
    try:
        data = json.loads(raw)
    except json.JSONDecodeError as e:
        raise ValueError(f"输出不是合法 JSON：{e}") from e
    try:
        result = BlockExtraction.model_validate(data)
    except ValidationError as e:
        raise ValueError(f"输出不符合约定结构：{e}") from e

    if result.disposition == "requirement" and not result.requirements:
        raise ValueError("disposition=requirement 但 requirements 为空")
    if result.disposition == "non_requirement" and result.requirements:
        raise ValueError("disposition=non_requirement 但 requirements 非空")
    #模型生成的原文子串校验闸门
    for i, req in enumerate(result.requirements):
        if not req.quote or req.quote not in block.text:
            raise ValueError(f"requirements[{i}].quote 不是块内容的逐字子串（禁止改写或编造引文）")
        for j, unc in enumerate(req.uncertainties):
            if not unc.quote or unc.quote not in block.text:
                raise ValueError(
                    f"requirements[{i}].uncertainties[{j}].quote 不是块内容的逐字子串")
    return result


def run_pipeline(version_id: int, text: str, file_type: str, llm: LlmClient) -> ExtractResponse:
    """完整管道：切块 → 逐块提取（含重试）→ 覆盖率检查 → 组装返回。

    需求的 seq 按块顺序统一编号；任何一块失败即抛 ExtractionError，不产出半份结果。
    """
    blocks = chunk(text, file_type)
    requirements: list[RequirementOut] = []
    accounted: set[str] = set()

    for block in blocks:
        result = _extract_with_retry(block, llm)
        accounted.add(block.block_id)
        for draft in result.requirements:
            requirements.append(RequirementOut(
                seq=len(requirements) + 1,
                title=draft.title,
                block_id=block.block_id,
                heading_path=block.heading_path,
                line_start=block.line_start,
                line_end=block.line_end,
                source_quote=draft.quote,
                business_rules=draft.business_rules,
                acceptance_criteria=draft.acceptance_criteria,
                uncertainties=draft.uncertainties,
            ))

    # 闸门 3：覆盖率。每个有内容的块必须有归宿——要么关联了需求，要么被显式标记为 non_requirement。防的是最隐蔽的故障：漏提
    missing = {b.block_id for b in blocks} - accounted
    if missing:
        raise ExtractionError(f"覆盖率检查失败，未处理的块：{sorted(missing)}")

    return ExtractResponse(
        version_id=version_id,
        model=llm.model,
        prompt_version=PROMPT_VERSION,
        blocks=[BlockOut(**vars(b)) for b in blocks],
        requirements=requirements,
    )


def _extract_with_retry(block: Block, llm: LlmClient) -> BlockExtraction:
    """单块提取 + 校验，失败带错误反馈重试（上限 MAX_RETRIES）。

    校验失败把错误文本回传模型促其修正；网络错误不计反馈只计次数。耗尽抛 ExtractionError。
    """
    feedback: str | None = None
    last_error = ""
    for attempt in range(MAX_RETRIES + 1):
        try:
            raw = llm.extract_block(block, error_feedback=feedback)
            return validate_block_output(raw, block)
        except ValueError as e:
            last_error = str(e)
            feedback = last_error
            log.warning("块 %s 第 %d 次校验失败：%s", block.block_id, attempt + 1, last_error)
        except Exception as e:
            # 网络 / 端点错误同样计入重试；耗尽后整体失败
            last_error = f"LLM 调用失败：{e}"
            feedback = None
            log.warning("块 %s 第 %d 次调用失败：%s", block.block_id, attempt + 1, last_error)
    raise ExtractionError(f"块 {block.block_id} 重试耗尽：{last_error}")
