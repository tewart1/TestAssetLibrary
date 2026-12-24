"""确定性切块器：原文定位的唯一生产者。

契约（与 Java 复核侧共享，改动视为破坏性变更）：
- 行号 1-based、含端点；lines = text.split("\\n")，不做任何规范化
- block.text = "\\n".join(lines[line_start - 1 : line_end])，逐字原文
- Markdown 按标题切小节，超长小节按空行段落二次切分；TXT/DOCX 退化为空行分段
- LLM 只引用 block_id，行号一律由本模块生成
"""

from dataclasses import dataclass, field

from markdown_it import MarkdownIt

# 单块字符上限：超过则按段落二次切分。取值兼顾主流模型上下文与逐块调用成本。
# 上限还受中转端点制约：实测其会掐断约 60s 的流式连接，3745 字块生成约 3130 tokens
# 需 43-48s，已贴边（实测一次 62s 被掐）；2000 字块约 25s，留足安全余量。
MAX_BLOCK_CHARS = 3000


@dataclass
class Block:
    """一个切块：定位（行号区间 + 标题路径）与逐字原文的绑定体。"""

    block_id: str
    line_start: int  # 1-based，含
    line_end: int    # 1-based，含
    text: str
    # 每次创建新对象时，都调用一次 list() 生成一个全新的空列表，否则在类定义时就会产生这个对象的list，创建多个对象就会共享一个list
    heading_path: list[str] = field(default_factory=list)


def chunk(text: str, file_type: str) -> list[Block]:
    """把解析产物切为有序块。空白文档返回空列表；块按行号升序、互不重叠。"""
    if not text.strip():
        return []

    lines = text.split("\n")
    if file_type == "md":
        sections = _md_sections(lines)
    else:
        # TXT / DOCX 解析产物：无标题结构，整篇强制按空行分段（不做尺寸短路）
        sections = [(0, len(lines), [])]

    blocks: list[Block] = []
    for start, end, path in sections:
        for seg_start, seg_end in _split_section(lines, start, end, force=(file_type != "md")):
            seg_text = "\n".join(lines[seg_start:seg_end])
            if not seg_text.strip():
                continue  # 纯空白段不占块，覆盖率闸门只关心有内容的块
            blocks.append(Block(
                block_id=f"B{len(blocks) + 1}",
                line_start=seg_start + 1,
                line_end=seg_end,
                text=seg_text,
                heading_path=list(path),
            ))
    return blocks


def _md_sections(lines: list[str]) -> list[tuple[int, int, list[str]]]:
    """
        按标题（任意层级）切小节，返回 (start0, end0, heading_path) 列表。
        1、先获取到所有标题的位置和层级。
        2、按标题层级构建章节范围。
    """
    # 把多行文本按 CommonMark 规范解析成 token 列表 。
    '''
        举例：# 1.2 结构化需
        解析结果：
            tokens[10]  # heading_open  tag="h1"  map=(行号, 结束行)   ← 标题开始
            tokens[11]  # inline       content="1.2 结构化需求"        ← 标题文字
            tokens[12]  # heading_close tag="h1"                      ← 标题结
    '''
    tokens = MarkdownIt("commonmark").parse("\n".join(lines))

    # 一个标题，文档里有几个标题，就有几个元素
    headings: list[tuple[int, int, str]] = []  # (line0, level, title)
    # enumerate 在遍历可迭代对象时同时拿到索引和元素
    for i, tok in enumerate(tokens):
        # tok.map 是这个标题在原文里的行号范
        if tok.type == "heading_open" and tok.map:
            # tok.tag 是 "h1"、"h2"、"h3" 这样的标签名。[1:] 去掉开头的 h，剩下 "1"、"2"，再转成整数，就得到标题层级。
            level = int(tok.tag[1:])
            title = tokens[i + 1].content if i + 1 < len(tokens) else ""
            headings.append((tok.map[0], level, title.strip()))

    # 一个章节（一段行范围），章节数，通常比标题数多 0 到 1 个（有导语时多 1 个）
    sections: list[tuple[int, int, list[str]]] = [] # （起始行 ，结束行 ，标题路径）
    # 整篇文档没有标题，就没法按标题切分。整篇当成一个小节，标题路径为空。
    if not headings:
        return [(0, len(lines), [])]
    # 很多文档开头有一段不隶属于任何章节的说明，比如项目名、日期或一段引言。这段内容在第一个标题之前，如果不单独处理就会丢失
    # 覆盖率校验要求每一行都必须归属某个块，所以把它单独做成一个小节，标题路径为空。
    if headings[0][0] > 0:
        sections.append((0, headings[0][0], []))  # 首个标题前的导语

    stack: list[tuple[int, str]] = [] # (level, title)
    for idx, (line0, level, title) in enumerate(headings):
        while stack and stack[-1][0] >= level:
            stack.pop()
        stack.append((level, title))
        end = headings[idx + 1][0] if idx + 1 < len(headings) else len(lines)
        sections.append((line0, end, [t for _, t in stack]))
    return sections


def _split_section(lines: list[str], start: int, end: int, force: bool = False) -> list[tuple[int, int]]:
    """小节不超限则整块返回；超限按空行段落贪心打包，单段仍超限则按行硬切。

    force=True（TXT/DOCX）：始终按空行分段，一段一块，不做贪心合并。
    切分保持行区间连续：空行归属前一段，块文本逐字可回放。
    """
    if not force and len("\n".join(lines[start:end])) <= MAX_BLOCK_CHARS:
        return [(start, end)]

    # 先按空行切成段落（空行挂在段尾，保证区间连续）
    paragraphs: list[tuple[int, int]] = []
    seg_start = start
    for i in range(start, end):
        if not lines[i].strip():
            paragraphs.append((seg_start, i + 1))
            seg_start = i + 1
    if seg_start < end:
        paragraphs.append((seg_start, end))

    # 单段超限：按行硬切，每块至少一行
    pieces: list[tuple[int, int]] = []
    for p_start, p_end in paragraphs:
        if len("\n".join(lines[p_start:p_end])) <= MAX_BLOCK_CHARS:
            pieces.append((p_start, p_end))
            continue
        cur = p_start
        while cur < p_end:
            hard_end = cur + 1
            while hard_end < p_end and len("\n".join(lines[cur:hard_end + 1])) <= MAX_BLOCK_CHARS:
                hard_end += 1
            pieces.append((cur, hard_end))
            cur = hard_end

    if force:
        return pieces

    # 贪心合并相邻小段，减少块数（即减少 LLM 调用次数）
    merged: list[tuple[int, int]] = []
    for p_start, p_end in pieces:
        if merged and len("\n".join(lines[merged[-1][0]:p_end])) <= MAX_BLOCK_CHARS:
            merged[-1] = (merged[-1][0], p_end)
        else:
            merged.append((p_start, p_end))
    return merged
