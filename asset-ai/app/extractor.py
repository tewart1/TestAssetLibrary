"""LLM 调用封装：OpenAI 兼容端点，全配置化。只做传输，不做校验。"""

import os

from openai import OpenAI

from .chunker import Block

# 提示词版本冻结记录；改动视为破坏性变更（与 normalizer_version 同一方法论）
PROMPT_VERSION = 1

SYSTEM_PROMPT = """你是需求文档结构化提取器。输入是需求文档中的一个文本块，你只依据该块内容输出 JSON，禁止编造。

输出 JSON 结构：
{
  "disposition": "requirement" 或 "non_requirement",
  "requirements": [
    {
      "title": "需求短标题",
      "quote": "支撑该需求的原文逐字引文（必须是输入文本的连续子串，不得改写任何字符）",
      "business_rules": ["原文中的业务规则，逐条列出"],
      "acceptance_criteria": ["原文中的验收条件，逐条列出"],
      "uncertainties": [
        {"type": "MISSING|AMBIGUOUS|CONFLICT", "description": "问题说明", "quote": "相关原文逐字引文"}
      ]
    }
  ]
}

规则：
1. 块内含需求（功能要求、业务规则、约束）→ disposition=requirement，requirements 非空；纯背景/说明/目录 → non_requirement，requirements 为空数组。
2. quote 必须是输入文本的逐字连续子串，一个字都不能改。
3. 原文没写验收条件 → 不要补写，记 uncertainties：type=MISSING。
4. "尽快、尽量、友好"等不可测表述 → type=AMBIGUOUS。
5. 块内规则互相矛盾 → type=CONFLICT。
6. business_rules / acceptance_criteria 只收录原文明确写出的内容，宁可留空并标 MISSING，不许推断补全。
7. 只输出 JSON，不要输出任何其他文字。"""


class LlmConfigError(Exception):
    """LLM 端点配置缺失。"""


class LlmClient:
    """OpenAI 兼容端点的薄封装：只发请求拿原始输出，校验归 pipeline。"""

    def __init__(self, base_url: str, api_key: str, model: str):
        """构造客户端。超时 180s（实测 3745 字块流式生成约 53s，留足余量）、
        关闭 SDK 内置重试——重试语义由管道统一控制。"""
        self.model = model
        self._client = OpenAI(base_url=base_url, api_key=api_key, timeout=180.0, max_retries=0)

    @classmethod
    def from_env(cls) -> "LlmClient":
        """从环境变量装配；缺任一项抛 LlmConfigError（接口层转 503）。"""
        base_url = os.environ.get("LLM_BASE_URL")
        api_key = os.environ.get("LLM_API_KEY")
        model = os.environ.get("LLM_MODEL")
        if not (base_url and api_key and model):
            raise LlmConfigError("缺少 LLM_BASE_URL / LLM_API_KEY / LLM_MODEL 环境变量")
        return cls(base_url, api_key, model)

    def extract_block(self, block: Block, error_feedback: str | None = None) -> str:
        """单块提取，返回原始 JSON 字符串。校验由 pipeline 负责。

        必须流式（stream=True）聚合输出：中转端点非流式路径在生成内容较长
        （实测 completion > 约 1500 tokens）时稳定返回 500 Internal Server Error
        （疑似网关整包缓冲超时）；流式下同样的请求正常返回。
        """
        user = f"文本块（block_id={block.block_id}）：\n<<<\n{block.text}\n>>>"
        if error_feedback:
            user += f"\n\n上次输出未通过程序校验，错误如下，请修正后重新输出完整 JSON：\n{error_feedback}"
        stream = self._client.chat.completions.create(
            model=self.model,
            messages=[
                {"role": "system", "content": SYSTEM_PROMPT},
                {"role": "user", "content": user},
            ],
            response_format={"type": "json_object"},
            temperature=0,
            stream=True,
        )
        parts: list[str] = []
        for event in stream:
            # 末尾事件（携带 usage）choices 为空，需判空
            if event.choices and event.choices[0].delta and event.choices[0].delta.content:
                parts.append(event.choices[0].delta.content)
        return "".join(parts)
