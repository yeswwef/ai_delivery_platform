#!/usr/bin/env python3
"""Build a single-file HTML book from the Markdown chapters."""
from pathlib import Path
import re
import markdown

BASE = Path(__file__).resolve().parent

CHAPTERS = [
    ("preface", "序章 · 全景与约定", "README.md"),
    ("ch00", "00 · 学习地图", "00-learning-map.md"),
    ("ch01", "01 · 工程底座与认证", "01-foundation.md"),
    ("ch02", "02 · 商品、购物车、订单与支付", "02-trade.md"),
    ("ch03", "03 · 商家履约、骑手与调度", "03-fulfillment.md"),
    ("ch04", "04 · AI 平台、SSE 与 RAG", "04-ai-platform.md"),
    ("ch05", "05 · Agent 与 AgentOps", "05-agent.md"),
    ("ch06", "06 · 多端前端与部署", "06-frontend.md"),
    ("ch07", "07 · 路线图与面试手册", "07-roadmap.md"),
]

LINK_MAP = {
    "README.md": "#preface",
    "00-learning-map.md": "#ch00",
    "01-foundation.md": "#ch01",
    "02-trade.md": "#ch02",
    "03-fulfillment.md": "#ch03",
    "04-ai-platform.md": "#ch04",
    "05-agent.md": "#ch05",
    "06-frontend.md": "#ch06",
    "07-roadmap.md": "#ch07",
}


def rewrite_links(text: str) -> str:
    def repl(m):
        label, href = m.group(1), m.group(2)
        if href in LINK_MAP:
            return f"[{label}]({LINK_MAP[href]})"
        return m.group(0)

    return re.sub(r"\[([^\]]+)\]\(([^)]+\.md)\)", repl, text)


def first_heading(text: str, fallback: str) -> str:
    m = re.search(r"^#\s+(.+)$", text, re.M)
    return m.group(1).strip() if m else fallback


def render_chapter(chapter_id: str, text: str) -> str:
    md = markdown.Markdown(extensions=["fenced_code", "tables", "sane_lists"])
    body = md.convert(rewrite_links(text))
    body = body.replace("<table>", '<div class="table-wrap"><table>').replace(
        "</table>", "</table></div>"
    )
    return f'<section class="chapter" id="{chapter_id}">\n{body}\n</section>'


def main() -> None:
    sidebar = []
    toc_items = []
    sections = []
    for chapter_id, label, filename in CHAPTERS:
        path = BASE / filename
        if not path.exists():
            raise FileNotFoundError(path)
        text = path.read_text(encoding="utf-8")
        title = first_heading(text, label)
        sidebar.append(
            f'<a class="nav-item" href="#{chapter_id}">'
            f'<span class="nav-label">{label}</span></a>'
        )
        toc_items.append(f'<li><a href="#{chapter_id}">{label}</a></li>')
        sections.append(render_chapter(chapter_id, text))

    html = f"""<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>真香外卖 · AI Native 设计规划与知识书</title>
<style>
  :root {{
    --bg: #f6f7fb; --ink: #1f2937; --muted: #64748b;
    --brand: #f59e0b; --brand-dark: #b45309; --violet: #4f46e5;
    --line: #e2e8f0; --code: #0f172a;
  }}
  * {{ box-sizing: border-box; }}
  html {{ scroll-behavior: smooth; }}
  body {{
    margin: 0; background: var(--bg); color: var(--ink);
    font-family: "Noto Sans SC", "Microsoft YaHei", "PingFang SC", system-ui, sans-serif;
    line-height: 1.8; font-size: 16px;
  }}
  a {{ color: var(--violet); text-decoration: none; }}
  a:hover {{ text-decoration: underline; }}

  .sidebar {{
    position: fixed; inset: 0 auto 0 0; width: 280px;
    background: #0b1220; color: #cbd5e1; padding: 28px 20px;
    overflow-y: auto; z-index: 10;
  }}
  .brand {{ display: flex; gap: 12px; align-items: center; margin-bottom: 8px; }}
  .brand-mark {{
    width: 42px; height: 42px; border-radius: 12px; flex: 0 0 42px;
    background: linear-gradient(135deg, #fbbf24, #f97316);
    display: grid; place-items: center; color: #fff; font-weight: 800; font-size: 18px;
  }}
  .brand-title {{ color: #fff; font-weight: 700; font-size: 17px; line-height: 1.4; }}
  .brand-sub {{ color: #94a3b8; font-size: 12px; margin-top: 2px; }}
  .sidebar .meta {{
    color: #94a3b8; font-size: 12px; margin: 18px 0 22px;
    border-top: 1px solid #1e293b; padding-top: 14px;
  }}
  .nav-item {{
    display: block; color: #cbd5e1; padding: 9px 12px; border-radius: 8px;
    font-size: 14px; margin-bottom: 3px; border-left: 2px solid transparent;
  }}
  .nav-item:hover {{ background: #111c31; color: #fff; text-decoration: none; }}
  .nav-label {{ display: block; }}

  .main {{ margin-left: 280px; padding: 48px 56px 80px; max-width: 1180px; }}
  .book-header {{
    background: linear-gradient(135deg, #111827 0%, #312e81 100%);
    color: #fff; border-radius: 20px; padding: 36px 40px; margin-bottom: 40px;
  }}
  .book-header h1 {{ margin: 0 0 10px; font-size: 32px; line-height: 1.35; }}
  .book-header p {{ margin: 0; color: #c7d2fe; font-size: 14px; }}
  .book-header .pills {{ margin-top: 18px; display: flex; flex-wrap: wrap; gap: 8px; }}
  .pill {{
    background: rgba(255,255,255,.12); border: 1px solid rgba(255,255,255,.2);
    color: #e0e7ff; padding: 4px 10px; border-radius: 999px; font-size: 12px;
  }}

  .chapter {{
    background: #fff; border: 1px solid var(--line); border-radius: 18px;
    padding: 40px 44px; margin-bottom: 36px;
    box-shadow: 0 10px 30px rgba(15, 23, 42, .04);
  }}
  .chapter > h1:first-child {{ margin-top: 0; }}
  h1 {{ font-size: 28px; line-height: 1.4; padding-bottom: 14px; border-bottom: 2px solid var(--brand); }}
  h2 {{ font-size: 22px; margin-top: 42px; padding-left: 12px; border-left: 4px solid var(--brand); }}
  h3 {{ font-size: 18px; margin-top: 30px; color: #334155; }}
  h4 {{ font-size: 16px; margin-top: 24px; }}
  p {{ margin: 12px 0; }}
  ul, ol {{ padding-left: 26px; }}
  li {{ margin: 6px 0; }}
  blockquote {{
    margin: 20px 0; padding: 14px 18px; background: #fffbeb;
    border-left: 4px solid var(--brand); color: #78350f; border-radius: 0 10px 10px 0;
  }}
  blockquote p {{ margin: 0; }}
  hr {{ border: none; border-top: 1px dashed var(--line); margin: 34px 0; }}

  code {{
    background: #eef2ff; color: #4338ca; padding: 2px 6px;
    border-radius: 5px; font-size: 90%;
    font-family: "JetBrains Mono", Consolas, "Cascadia Code", monospace;
  }}
  pre {{
    background: var(--code); color: #e2e8f0; padding: 18px 20px;
    border-radius: 12px; overflow-x: auto; line-height: 1.6;
    font-size: 13px; margin: 18px 0;
  }}
  pre code {{ background: transparent; color: inherit; padding: 0; font-size: inherit; }}

  .table-wrap {{ overflow-x: auto; margin: 18px 0; }}
  table {{ width: 100%; border-collapse: collapse; font-size: 14px; min-width: 560px; }}
  th, td {{ border: 1px solid var(--line); padding: 10px 12px; text-align: left; vertical-align: top; }}
  th {{ background: #f8fafc; color: #334155; font-weight: 600; }}
  tr:nth-child(even) td {{ background: #fcfdff; }}

  .chapter a {{ word-break: break-word; }}
  .footer {{ color: var(--muted); font-size: 12px; text-align: center; padding: 20px 0 0; }}
  .toc-page {{ display: none; }}
  .toc-page h2 {{ margin-top: 0; }}
  .toc-page ol {{ columns: 2; column-gap: 48px; padding-left: 0; list-style: none; }}
  .toc-page li {{ break-inside: avoid; margin: 12px 0; }}
  .toc-page li a::before {{ content: "— "; color: var(--brand); }}
  .toc-page a {{ color: #1f2937; }}
  .toc-note {{
    margin-top: 40px; color: #475569; font-size: 13px;
    border-top: 1px dashed var(--line); padding-top: 18px;
  }}

  @media (max-width: 980px) {{
    .sidebar {{ display: none; }}
    .main {{ margin-left: 0; padding: 22px 16px 50px; }}
    .chapter {{ padding: 26px 20px; border-radius: 14px; }}
    .book-header {{ padding: 26px 22px; }}
    .book-header h1 {{ font-size: 24px; }}
    h1 {{ font-size: 23px; }}
    h2 {{ font-size: 19px; }}
  }}
  @media print {{
    .sidebar {{ display: none; }}
    .main {{ margin: 0; padding: 0; max-width: none; }}
    body {{ background: #fff; font-size: 11pt; }}
    .chapter {{ border: none; box-shadow: none; padding: 0; margin: 0; page-break-before: always; }}
    .chapter:first-of-type {{ page-break-before: auto; }}
    pre {{ white-space: pre-wrap; }}
    a {{ color: inherit; }}
    .toc-page {{ display: block; page-break-after: always; padding: 8px 0 0; }}
    .toc-page h2 {{ font-size: 26px; border-left: none; padding-left: 0; border-bottom: 2px solid var(--brand); padding-bottom: 12px; }}
    .toc-page ol {{ font-size: 15px; line-height: 1.9; }}
  }}
</style>
</head>
<body>
<aside class="sidebar">
  <div class="brand">
    <div class="brand-mark">真</div>
    <div>
      <div class="brand-title">真香外卖<br>AI Native 平台</div>
      <div class="brand-sub">设计规划与知识书</div>
    </div>
  </div>
  <div class="meta">v1.0 · 2026.12<br>4 端 1 后端 · 2C2G 可部署</div>
  {''.join(sidebar)}
</aside>
<main class="main">
  <header class="book-header">
    <h1>真香外卖 · AI Native 设计规划与知识书</h1>
    <p>从工程底座、交易履约，到 RAG、Agent 与 AgentOps 的完整落地手册。</p>
    <div class="pills">
      <span class="pill">Java 21 + Spring Boot 3.5</span>
      <span class="pill">Spring AI 1.1</span>
      <span class="pill">MySQL · Redis · Qdrant</span>
      <span class="pill">Vue 3 · uni-app</span>
      <span class="pill">4 端 1 后端</span>
    </div>
  </header>
  <nav class="toc-page">
    <h2>目录</h2>
    <ol>
      {''.join(toc_items)}
    </ol>
    <p class="toc-note">建议顺序：00 学习地图 → 01 底座 → 02 交易 → 03 履约 → 04 RAG → 05 Agent → 06 前端与部署 → 07 面试。<br>
    每一章都可独立阅读；接口表可直接当开发清单。</p>
  </nav>
  {''.join(sections)}
  <div class="footer">真香外卖 · 设计规划与知识书 · v1.0 · 2026-12</div>
</main>
</body>
</html>
"""
    out = BASE / "book.html"
    out.write_text(html, encoding="utf-8")
    print(f"wrote {out} ({out.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
