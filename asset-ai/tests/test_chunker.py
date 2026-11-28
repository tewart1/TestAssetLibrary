"""切块器单测：定位契约是本模块存在的理由，逐条验证。"""

import app.chunker as chunker
from app.chunker import Block, chunk


def _assert_verbatim(text: str, blocks: list[Block]):
    """核心契约：每块文本逐字等于原文对应行区间；块有序且不重叠。"""
    lines = text.split("\n")
    prev_end = 0
    for b in blocks:
        assert b.text == "\n".join(lines[b.line_start - 1:b.line_end])
        assert b.line_start > prev_end
        assert b.line_end >= b.line_start
        prev_end = b.line_end


def test_md_sections_and_heading_path():
    """Markdown 按标题切小节：导语独立成块，标题路径与 1-based 行号正确。"""
    text = "导语一行\n\n# 登录模块\n\n## 密码登录\n\n规则A\n\n## 验证码登录\n\n规则B\n"
    blocks = chunk(text, "md")
    _assert_verbatim(text, blocks)
    assert [b.heading_path for b in blocks] == [
        [], ["登录模块"], ["登录模块", "密码登录"], ["登录模块", "验证码登录"],
    ]
    assert [b.block_id for b in blocks] == ["B1", "B2", "B3", "B4"]
    # 密码登录小节含标题行与规则行，行号 1-based
    assert blocks[2].line_start == 5
    assert "规则A" in blocks[2].text


def test_heading_level_pop():
    """标题层级栈：同级弹出、下级继承，路径不串层。"""
    text = "# A\n\n## A1\n\n### A1a\n\n## A2\n\n# B\n"
    blocks = chunk(text, "md")
    paths = [b.heading_path for b in blocks]
    assert paths == [["A"], ["A", "A1"], ["A", "A1", "A1a"], ["A", "A2"], ["B"]]


def test_list_group_stays_in_one_block():
    """未超限的列表组保持整块，不逐条拆散（顺序是语义）。"""
    text = "## 规则\n\n- 规则1\n- 规则2\n- 规则3\n"
    blocks = chunk(text, "md")
    assert len(blocks) == 1
    assert "- 规则1\n- 规则2\n- 规则3" in blocks[0].text


def test_code_fence_hash_is_not_heading():
    """代码围栏内的 # 是注释不是标题，用 token 识别而非正则的原因。"""
    text = "# 真标题\n\n```bash\n# 这只是注释\n```\n"
    blocks = chunk(text, "md")
    assert len(blocks) == 1
    assert "# 这只是注释" in blocks[0].text


def test_long_section_subsplit(monkeypatch):
    """超长小节二次切分：共享标题路径，行区间连续覆盖整个小节。"""
    monkeypatch.setattr(chunker, "MAX_BLOCK_CHARS", 60)
    para = "这是一段足够长的需求描述文字。" * 3
    text = f"## 长小节\n\n{para}\n\n{para}\n\n{para}\n"
    blocks = chunk(text, "md")
    _assert_verbatim(text, blocks)
    assert len(blocks) > 1
    assert all(b.heading_path == ["长小节"] for b in blocks)
    # 区间连续覆盖整个小节（含标题行）
    assert blocks[0].line_start == 1
    assert blocks[-1].line_end == len(text.split("\n"))


def test_single_paragraph_hard_split(monkeypatch):
    """无空行的超长单段按行硬切，每块至少一行且逐字可回放。"""
    monkeypatch.setattr(chunker, "MAX_BLOCK_CHARS", 20)
    text = "无空行的超长段落\n" + "字" * 100
    blocks = chunk(text, "txt")
    _assert_verbatim(text, blocks)
    assert len(blocks) > 1


def test_txt_blank_line_paragraphs():
    """TXT 退化为空行分段：不识别标题，一段一块。"""
    text = "# 不是标题\n\n第二段\n\n\n第三段"
    blocks = chunk(text, "txt")
    _assert_verbatim(text, blocks)
    assert all(b.heading_path == [] for b in blocks)
    assert len(blocks) == 3


def test_empty_and_whitespace():
    """空文档与纯空白文档返回空列表，不产生块。"""
    assert chunk("", "md") == []
    assert chunk("  \n\n\t\n", "txt") == []


def test_crlf_verbatim():
    """CRLF 不做规范化：\\r 原样保留在块文本中，逐字契约不变。"""
    text = "# 标题\r\n\r\n规则\r\n"
    blocks = chunk(text, "md")
    _assert_verbatim(text, blocks)
    # 尾部空行归属最后一个内容块，逐字契约不变
    assert blocks[-1].text == text
