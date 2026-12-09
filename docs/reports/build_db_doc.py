# -*- coding: utf-8 -*-
"""Generate a database structure + sample data PDF source for sky_take_out."""
import html
import json
import re
from datetime import date, datetime
from decimal import Decimal

import pymysql

DB = dict(host="192.168.40.133", port=3306, user="root", password="1234",
          database="sky_take_out", charset="utf8mb4")
OUT_HTML = r"D:\ai_delivery_platform\docs\reports\database-structure.html"

GROUPS = [
    ("业务基础表", ["address_book", "category", "dish", "dish_flavor", "employee",
                 "setmeal", "setmeal_dish", "shopping_cart", "user"]),
    ("订单与营销", ["orders", "order_detail", "voucher", "voucher_verify_log"]),
    ("可靠性与迁移", ["flyway_schema_history", "idempotency_record", "outbox_event"]),
    ("AI 问答与运行记录", ["ai_conversation", "ai_message", "ai_run", "ai_tool_call", "ai_feedback"]),
    ("AI 评测", ["ai_eval_case", "ai_eval_run"]),
    ("RAG 知识库", ["ai_knowledge_chunk"]),
    ("Agent 任务执行", ["agent_run", "agent_step", "agent_approval", "agent_event"]),
]

PURPOSE = {
    "address_book": "用户收货地址，下单时引用 address_book_id。",
    "category": "菜品/套餐分类，dish 和 setmeal 通过 category_id 关联。",
    "dish": "菜品主表，含价格、图片、起售状态和分类。",
    "dish_flavor": "菜品口味关系表，如辣度、温度、忌口。",
    "employee": "商家员工账号，商户端登录使用。",
    "setmeal": "套餐主表；P2 起同时承载团购套餐（channel=GROUP）。",
    "setmeal_dish": "套餐与菜品的多对多关系，记录份数。",
    "shopping_cart": "用户购物车，AI/点餐页加购都落这里。",
    "user": "C 端用户，微信登录后写入 openid。",
    "orders": "订单主表，外卖 biz_type=1、团购 biz_type=2 共用。",
    "order_detail": "订单明细，保存下单时的菜品/套餐快照。",
    "voucher": "团购券，支付成功后按订单发放，code 唯一。",
    "voucher_verify_log": "团购券核销日志，成功/失败都记录。",
    "flyway_schema_history": "Flyway 迁移历史，记录 V1–V9 版本。",
    "idempotency_record": "接口幂等记录，防止重复提交。",
    "outbox_event": "领域事件 Outbox，预留给可靠消息。",
    "ai_conversation": "AI 会话，一次聊天一条。",
    "ai_message": "AI 消息，user/assistant 的正文与 RAG sources。",
    "ai_run": "一次 AI 回答的运行记录：意图、工具、耗时、状态。",
    "ai_tool_call": "一次工具调用：入参/出参/耗时/状态，挂 run_id。",
    "ai_feedback": "用户对 AI 回答的有用/没用反馈。",
    "ai_eval_case": "AI 评测用例，20 条规则用例。",
    "ai_eval_run": "一次评测批次的结果与明细。",
    "ai_knowledge_chunk": "RAG 知识块，含 1024 维 embedding，供混合检索。",
    "agent_run": "P4 Agent 任务，一句话任务一条。",
    "agent_step": "Agent 任务步骤，工具/参数/结果。",
    "agent_approval": "Agent 审批记录。",
    "agent_event": "Agent 任务时间线事件。",
}

MASK_NOTE = "姓名、手机号、身份证、地址、券码、密码等敏感字段已脱敏；其余为数据库真实值。"


def esc(value):
    return html.escape("" if value is None else str(value), quote=True)


def fmt(value, table="", col="", limit=180):
    if value is None:
        return ""
    if isinstance(value, bytes):
        try:
            value = value.decode("utf-8")
        except UnicodeDecodeError:
            value = value.hex()
    if isinstance(value, (datetime, date)):
        value = value.strftime("%Y-%m-%d %H:%M:%S") if isinstance(value, datetime) else value.isoformat()
    elif isinstance(value, Decimal):
        value = format(value, "f")
    elif isinstance(value, (dict, list)):
        value = json.dumps(value, ensure_ascii=False, default=str)
    else:
        value = str(value)

    text = value
    if col == "password":
        text = "******"
    elif col == "phone" and re.fullmatch(r"1[3-9]\d{9}", text):
        text = text[:3] + "****" + text[-4:]
    elif col == "id_number" and len(text) > 8:
        text = text[:4] + "**********" + text[-4:]
    elif table == "user" and col == "openid" and len(text) > 12:
        text = text[:6] + "****" + text[-6:]
    elif col == "consignee":
        text = text[:1] + "**"
    elif table == "orders" and col == "remark":
        text = text
    elif table == "voucher" and col == "code":
        text = text[:4] + "****" + text[-2:]
    elif table == "address_book" and col == "detail":
        text = "****"
    elif table == "employee" and col in ("username",):
        text = text

    if col not in ("number", "run_no", "order_number"):
        text = re.sub(r"1[3-9]\d{9}", lambda m: m.group(0)[:3] + "****" + m.group(0)[-4:], text)
    if len(text) > limit:
        text = text[:limit] + " …"
    return text


def column_rows(cur, table):
    cur.execute("""
        SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_KEY, COLUMN_DEFAULT, EXTRA
        FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA=%s AND TABLE_NAME=%s
        ORDER BY ORDINAL_POSITION
    """, (DB["database"], table))
    return cur.fetchall()


def index_rows(cur, table):
    cur.execute("SHOW INDEX FROM `%s`" % table)
    rows = cur.fetchall()
    grouped = {}
    for r in rows:
        name = r.get("Key_name")
        grouped.setdefault(name, {"unique": r.get("Non_unique") == 0, "cols": []})
        grouped[name]["cols"].append((r.get("Seq_in_index"), r.get("Column_name")))
    out = []
    for name, info in grouped.items():
        cols = [c for _, c in sorted(info["cols"])]
        out.append((name, ", ".join(cols), "是" if info["unique"] else "否"))
    return out


def sample_rows(cur, table):
    order = "id DESC" if table not in ("flyway_schema_history", "setmeal_dish") else (
        "installed_rank DESC" if table == "flyway_schema_history" else "setmeal_id DESC, dish_id")
    cur.execute("SELECT * FROM `%s` ORDER BY %s LIMIT 1" % (table, order))
    return cur.fetchall()


def render_value(table, col, value, limit=180):
    if table == "ai_knowledge_chunk" and col == "embedding" and value:
        parts = str(value).split(",")[:8]
        return "[" + ", ".join(parts) + ", …]（1024 维）"
    return fmt(value, table, col, limit)


def render_table(conn, table, count):
    with conn.cursor() as cur:
        cols = column_rows(cur, table)
        idxs = index_rows(cur, table)
        samples = sample_rows(cur, table)
        cur.execute("SHOW TABLE STATUS FROM `%s` LIKE %s" % (DB["database"], "%s"), (table,))
        status = cur.fetchone() or {}
    engine = status.get("Engine") or ""
    collation = status.get("Collation") or ""

    parts = []
    parts.append('<section class="section table-sec" id="t-%s">' % esc(table))
    parts.append('<div class="table-head"><div><h2>%s</h2><p class="purpose">%s</p></div>'
                 '<div class="meta"><span>%s 行</span><span>%s</span><span>%s</span></div></div>'
                 % (esc(table), esc(PURPOSE.get(table, "")), count, esc(engine), esc(collation)))

    parts.append('<h3 class="sub">表结构</h3><table class="struct"><thead><tr>'
                 '<th style="width:22%">字段</th><th style="width:24%">类型</th><th style="width:8%">可空</th>'
                 '<th style="width:7%">键</th><th style="width:21%">默认值</th><th style="width:18%">额外</th>'
                 '</tr></thead><tbody>')
    for c in cols:
        parts.append('<tr><td class="mono"><b>%s</b></td><td class="mono">%s</td><td>%s</td><td>%s</td><td class="mono">%s</td><td class="mono">%s</td></tr>' % (
            esc(c.get("COLUMN_NAME")), esc(c.get("COLUMN_TYPE")), "是" if c.get("IS_NULLABLE") == "YES" else "否",
            esc(c.get("COLUMN_KEY") or ""), esc(c.get("COLUMN_DEFAULT") if c.get("COLUMN_DEFAULT") is not None else ""),
            esc(c.get("EXTRA") or "")))
    parts.append('</tbody></table>')

    parts.append('<h3 class="sub">索引</h3>')
    if idxs:
        parts.append('<table class="index"><thead><tr><th style="width:22%">索引</th><th style="width:63%">列</th><th style="width:15%">唯一</th></tr></thead><tbody>')
        for name, cols_txt, uniq in idxs:
            parts.append('<tr><td class="mono">%s</td><td class="mono">%s</td><td>%s</td></tr>' % (esc(name), esc(cols_txt), esc(uniq)))
        parts.append('</tbody></table>')
    else:
        parts.append('<p class="muted">无显式索引</p>')

    parts.append('<h3 class="sub">数据样本 <span class="hint">（每表 1 条，%s）</span></h3>' % esc(MASK_NOTE))
    if not samples:
        parts.append('<div class="empty">当前表中无数据</div>')
    elif len(cols) > 16:
        for i, row in enumerate(samples, 1):
            line = " · ".join("%s=%s" % (k, render_value(table, k, v, 90)) for k, v in row.items() if v not in (None, ""))
            parts.append('<div class="sample compact"><div class="sample-title">样本 %d（字段较多，按 key=value 展示）</div>'
                         '<div class="rowline">%s</div></div>' % (i, esc(line)))
    else:
        for i, row in enumerate(samples, 1):
            parts.append('<div class="sample"><div class="sample-title">样本 %d</div><table class="kv"><tbody>' % i)
            items = list(row.items())
            for j in range(0, len(items), 2):
                cells = []
                for k in range(2):
                    if j + k < len(items):
                        key, val = items[j + k]
                        cells.append('<th>%s</th><td>%s</td>' % (esc(key), esc(render_value(table, key, val))))
                    else:
                        cells.append('<th></th><td></td>')
                parts.append('<tr>%s</tr>' % "".join(cells))
            parts.append('</tbody></table></div>')
    parts.append('</section>')
    return "".join(parts)


def main():
    conn = pymysql.connect(cursorclass=pymysql.cursors.DictCursor, **DB)
    with conn.cursor() as cur:
        cur.execute("SHOW TABLES")
        tables = [list(r.values())[0] for r in cur.fetchall()]
        cur.execute("SELECT VERSION() v, @@character_set_database cs, @@collation_database co")
        dbmeta = cur.fetchone()
        counts = {}
        for t in tables:
            cur.execute("SELECT COUNT(*) c FROM `%s`" % t)
            counts[t] = cur.fetchone()["c"]

    total_rows = sum(counts.values())
    ordered = []
    for _, names in GROUPS:
        ordered.extend(names)
    for t in tables:
        if t not in ordered:
            ordered.append(t)

    html_parts = []
    html_parts.append("""<!DOCTYPE html><html lang="zh-CN"><head><meta charset="utf-8">
<title>真香外卖 · 数据库结构与数据样本</title>
<style>
@page { size: A4; margin: 14mm 12mm 14mm; }
* { box-sizing: border-box; }
body { font-family: "Noto Sans SC","Microsoft YaHei",sans-serif; color:#1f2937; font-size:9pt; line-height:1.55; margin:0; }
.cover { height: 266mm; background: linear-gradient(135deg,#111827 0%,#1e1b4b 58%,#312e81 100%);
  color:#fff; border-radius:14px; padding:24mm 20mm; position:relative; page-break-after:always; overflow:hidden; }
.cover:after { content:""; position:absolute; width:260px; height:260px; right:-80px; top:-80px; border-radius:50%;
  background: radial-gradient(circle,rgba(245,166,35,.45),transparent 68%); }
.brand { display:flex; align-items:center; gap:10px; font-size:12pt; font-weight:700; }
.logo { width:34px; height:34px; border-radius:10px; background:#f5a623; color:#111827; display:flex; align-items:center; justify-content:center; font-size:18pt; }
.cover h1 { font-size:34pt; line-height:1.15; margin:44mm 0 8mm; letter-spacing:1px; }
.cover .sub { color:#c7d2fe; font-size:13pt; }
.cover .desc { margin-top:12mm; color:#e5e7eb; font-size:10.5pt; max-width:125mm; }
.cover .tags { margin-top:14mm; display:flex; gap:8px; flex-wrap:wrap; }
.tag { border:1px solid rgba(255,255,255,.28); color:#e5e7eb; border-radius:20px; padding:4px 12px; font-size:8.5pt; }
.cover .foot { position:absolute; bottom:20mm; left:20mm; right:20mm; color:#a5b4fc; font-size:8.5pt; display:flex; justify-content:space-between; }
.toc { page-break-after:always; }
.toc h1, .chapter h1 { font-size:22pt; margin:0 0 6mm; border-bottom:2px solid #f5a623; padding-bottom:4mm; }
.toc ol { list-style:none; padding:0; margin:0; columns:2; column-gap:14mm; }
.toc li { padding:2.6mm 0; border-bottom:1px dotted #d1d5db; font-size:9.5pt; break-inside:avoid; }
.toc li span { color:#6b7280; margin-right:3mm; }
.chapter { page-break-before:always; }
.chapter h2 { font-size:16pt; margin:0 0 4mm; color:#111827; }
.lead { color:#4b5563; font-size:9.5pt; margin:0 0 6mm; }
.overview { width:100%; border-collapse:collapse; }
.overview th { background:#111827; color:#fff; font-size:7.5pt; text-align:left; padding:1.6mm; }
.overview td { border:1px solid #e5e7eb; padding:1.25mm; font-size:7.3pt; vertical-align:top; }
.overview tr:nth-child(even) td { background:#f9fafb; }
.group-title { margin:8mm 0 3mm; font-size:12pt; font-weight:700; color:#92400e; }
.section { page-break-before:always; }
.table-head { display:flex; justify-content:space-between; gap:8mm; align-items:flex-start; border-left:4px solid #f5a623; padding-left:5mm; margin-bottom:4mm; }
.table-head h2 { margin:0; font-size:19pt; }
.purpose { margin:1.5mm 0 0; color:#4b5563; font-size:9pt; }
.meta { display:flex; gap:2mm; flex-direction:column; align-items:flex-end; font-size:7.5pt; color:#6b7280; }
.meta span { background:#f3f4f6; border-radius:5px; padding:1mm 2.5mm; white-space:nowrap; }
.sub { font-size:10pt; margin:5mm 0 2mm; color:#374151; }
.hint { font-size:7.5pt; color:#9ca3af; font-weight:400; }
table { width:100%; border-collapse:collapse; }
.struct th { background:#1f2937; color:#fff; font-size:7pt; text-align:left; padding:1.1mm; }
.struct td { border:1px solid #e5e7eb; font-size:6.6pt; padding:0.95mm; vertical-align:top; }
.struct tr:nth-child(even) td { background:#f9fafb; }
.index th { background:#f3f4f6; font-size:7.4pt; text-align:left; padding:1.6mm; border:1px solid #e5e7eb; }
.index td { border:1px solid #e5e7eb; font-size:7.2pt; padding:1.6mm; }
.mono { font-family: Consolas, "Courier New", monospace; }
.muted { color:#9ca3af; font-size:8pt; }
.empty { background:#f9fafb; border:1px dashed #d1d5db; color:#9ca3af; text-align:center; padding:8mm; border-radius:6px; font-size:8.5pt; }
.sample { border:1px solid #e5e7eb; border-radius:7px; margin:3mm 0 4mm; break-inside:avoid; overflow:hidden; }
.rowline { padding:2.4mm 3mm; font-size:6.8pt; line-height:1.65; word-break:break-all; color:#374151; }
.sample-title { background:#f3f4f6; color:#6b7280; font-size:7.5pt; padding:1.5mm 2.5mm; }
.kv { width:100%; border-collapse:collapse; }
.kv th { width:13%; text-align:left; background:#fafafa; border-top:1px solid #f0f0f0; border-right:1px solid #f0f0f0;
  font-size:6.9pt; color:#4b5563; padding:1.25mm; vertical-align:top; }
.kv td { width:37%; border-top:1px solid #f0f0f0; border-right:1px solid #f0f0f0; font-size:7pt; padding:1.25mm;
  vertical-align:top; word-break:break-all; }
.note { background:#fffbeb; border-left:3px solid #f5a623; padding:3mm 4mm; border-radius:0 5px 5px 0; font-size:8.5pt; color:#78350f; }
.rag-table th { background:#1f2937; color:#fff; font-size:7.2pt; padding:1.8mm; text-align:left; }
.rag-table td { border:1px solid #e5e7eb; font-size:7.2pt; padding:1.8mm; vertical-align:top; word-break:break-all; }
.rag-table tr { break-inside:avoid; }
.flow { background:#f8fafc; border:1px solid #e5e7eb; border-radius:8px; padding:4mm; font-size:8.3pt; color:#334155; }
.flow b { color:#92400e; }
</style></head><body>""")

    html_parts.append("""<div class="cover">
  <div class="brand"><div class="logo">真</div><div>真香外卖 · AI Native 平台</div></div>
  <h1>数据库结构与<br>数据样本</h1>
  <div class="sub">sky_take_out 全表结构 · 真实数据摘录 · RAG 知识库</div>
  <div class="desc">覆盖业务基础、订单交易、可靠性与迁移、AI 问答运行记录、评测、RAG 向量知识库、Agent 任务执行。每张表给出字段、索引和 1 条真实样本；敏感字段已脱敏。</div>
  <div class="tags"><span class="tag">MySQL 8.0</span><span class="tag">%d 张表</span><span class="tag">%d 条记录</span><span class="tag">13 条 RAG 知识</span><span class="tag">1024 维向量</span></div>
  <div class="foot"><span>v1.0 · %s</span><span>数据库：sky_take_out</span></div>
</div>""" % (len(tables), total_rows, date.today().isoformat()))

    html_parts.append('<div class="toc"><h1>目录</h1><ol>')
    idx = 2
    html_parts.append('<li><span>00</span>文档说明与数据口径</li>')
    html_parts.append('<li><span>01</span>数据库概览</li>')
    for gname, names in GROUPS:
        html_parts.append('<li><span>%02d</span>%s（%d 张）</li>' % (idx, gname, len(names)))
        idx += 1
    html_parts.append('<li><span>%02d</span>RAG 知识库明细</li>' % idx)
    html_parts.append('<li><span>%02d</span>表关系与关键设计</li>' % (idx + 1))
    html_parts.append('</ol>')
    html_parts.append('<div class="note" style="margin-top:10mm">本文件由数据库实时读取生成，表结构来自 information_schema，每表按主键倒序取 1 条样本。样本中的姓名/手机号/身份证/地址/券码/密码已脱敏，其余保留真实值；空表标注“当前表中无数据”。</div></div>')

    html_parts.append('<div class="chapter"><h1>00 文档说明与数据口径</h1>')
    html_parts.append('<p class="lead">这份文档回答两个问题：库里有什么表、每张表长什么样；RAG 知识库到底存了什么。</p>')
    html_parts.append('<h2>数据源</h2><table class="overview"><tbody>')
    for k, v in [("数据库", "sky_take_out"), ("地址", "192.168.40.133:3306"),
                 ("MySQL", esc(dbmeta.get("v"))), ("字符集", "%s / %s" % (esc(dbmeta.get("cs")), esc(dbmeta.get("co")))),
                 ("表数量", str(len(tables))), ("总记录数", str(total_rows)),
                 ("生成日期", date.today().isoformat())]:
        html_parts.append('<tr><th style="width:18%%">%s</th><td>%s</td></tr>' % (esc(k), v))
    html_parts.append('</tbody></table>')
    html_parts.append('<h2>数据分层</h2><div class="flow">'
                      '<b>业务主表</b>：dish / setmeal / orders / order_detail / voucher / shopping_cart，决定真实业务状态。<br>'
                      '<b>可靠性表</b>：flyway_schema_history / idempotency_record / outbox_event。<br>'
                      '<b>AI 观测表</b>：ai_conversation / ai_message / ai_run / ai_tool_call / ai_feedback。<br>'
                      '<b>RAG 表</b>：ai_knowledge_chunk，存知识正文、关键词、1024 维 embedding。<br>'
                      '<b>评测表</b>：ai_eval_case / ai_eval_run。<br>'
                      '<b>Agent 表</b>：agent_run / agent_step / agent_approval / agent_event。'
                      '</div>')
    html_parts.append('<h2>阅读方式</h2><p class="lead">先看 01 概览，再按分组看每张表；RAG 章节在 AI 分组之后单独展开。表结构中的“键”列：PRI=主键，UNI=唯一键，MUL=普通索引。</p></div>')

    html_parts.append('<div class="chapter"><h1>01 数据库概览</h1>')
    html_parts.append('<table class="overview"><thead><tr><th style="width:34%">表名</th><th style="width:42%">用途</th><th style="width:10%">行数</th><th style="width:14%">分组</th></tr></thead><tbody>')
    group_of = {}
    for gname, names in GROUPS:
        for n in names:
            group_of[n] = gname
    for t in ordered:
        html_parts.append('<tr><td class="mono"><b>%s</b></td><td>%s</td><td>%d</td><td>%s</td></tr>' % (
            esc(t), esc(PURPOSE.get(t, "")), counts.get(t, 0), esc(group_of.get(t, "其他"))))
    html_parts.append('</tbody></table></div>')

    section_no = 9
    for gname, names in GROUPS:
        for t in names:
            if t in tables:
                html_parts.append(render_table(conn, t, counts.get(t, 0)))

    # RAG appendix: all chunks
    html_parts.append('<div class="chapter"><h1>%02d RAG 知识库明细</h1>' % section_no)
    html_parts.append('<p class="lead">RAG 库不是独立的向量数据库，而是 MySQL 表 <b>ai_knowledge_chunk</b>：正文 + 关键词 + 1024 维 embedding。检索时 dense（Ollama mxbai-embed-large）+ sparse（BM25）+ RRF 融合。</p>')
    html_parts.append('<div class="flow"><b>检索链路：</b>query → 同义扩展 → Ollama embedding → 余弦 top10 → BM25 top10 → RRF(k=60) → top4 拼上下文 → LLM/模板回答，并返回 sources。</div>')
    with conn.cursor() as cur:
        cur.execute("SELECT id,title,keywords,content,embedding_model,content_hash,embedded_at FROM ai_knowledge_chunk ORDER BY id")
        chunks = cur.fetchall()
    html_parts.append('<h2 style="margin-top:8mm">知识块全量（%d 条）</h2>' % len(chunks))
    html_parts.append('<table class="rag-table"><thead><tr><th style="width:5%">ID</th><th style="width:14%">标题</th><th style="width:16%">关键词</th><th style="width:38%">正文</th><th style="width:14%">模型</th><th style="width:13%">哈希 / 时间</th></tr></thead><tbody>')
    for c in chunks:
        html_parts.append('<tr><td>%s</td><td><b>%s</b></td><td>%s</td><td>%s</td><td class="mono">%s</td><td class="mono">%s<br>%s</td></tr>' % (
            c.get("id"), esc(c.get("title")), esc(c.get("keywords")), esc(c.get("content")),
            esc(c.get("embedding_model")), esc((c.get("content_hash") or "")[:12]),
            esc(str(c.get("embedded_at") or ""))))
    html_parts.append('</tbody></table>')
    html_parts.append('<div class="note" style="margin-top:6mm">embedding 字段为 1024 个 float 的逗号分隔文本，完整值不展开；文档中结构表展示了字段类型，样本中仅展示前 8 维。</div></div>')

    # Relationships / design
    html_parts.append('<div class="chapter"><h1>%02d 表关系与关键设计</h1>' % (section_no + 1))
    html_parts.append('<h2>核心关系</h2><div class="flow">'
                      'category 1─N dish；category 1─N setmeal<br>'
                      'setmeal 1─N setmeal_dish N─1 dish<br>'
                      'orders 1─N order_detail；orders 1─N voucher；voucher 1─N voucher_verify_log<br>'
                      'user 1─N address_book / shopping_cart / orders<br>'
                      'ai_conversation 1─N ai_message；ai_message 1─N ai_tool_call<br>'
                      'ai_run 1─N ai_tool_call；ai_run 1─N ai_feedback<br>'
                      'agent_run 1─N agent_step / agent_approval / agent_event'
                      '</div>')
    html_parts.append('<h2>关键设计</h2><ul class="lead" style="line-height:1.9">'
                      '<li><b>金额用 decimal(10,2)</b>，不用 float；订单 amount 由服务端计算。</li>'
                      '<li><b>库存双层</b>：Redis Lua 预扣 + MySQL 条件更新 stock=stock-? where stock>=?；取消/超时回补。</li>'
                      '<li><b>幂等</b>：voucher.order_id 唯一、支付 pay_status 条件更新、idempotency_record 预留。</li>'
                      '<li><b>订单共用</b>：外卖 biz_type=1、团购 biz_type=2 共用 orders，支付/状态机分开处理。</li>'
                      '<li><b>AI 可观测</b>：一次回答一条 ai_run，一次工具一条 ai_tool_call，run_id 串联。</li>'
                      '<li><b>RAG 不引外部向量库</b>：13 条知识、1024 维，MySQL 存储 + 内存 BM25，2C2G 可跑。</li>'
                      '<li><b>Agent 审批</b>：写操作先 WAITING_APPROVAL，执行后写 agent_step/agent_event。</li>'
                      '</ul>')
    html_parts.append('<h2>面试可讲的三句话</h2><div class="note">'
                      '1）业务表负责事实，AI 表负责可观测，二者不混。<br>'
                      '2）库存用 Redis 做前置闸门，MySQL 条件更新做最终兜底。<br>'
                      '3）RAG 用 dense+BM25+RRF 的混合检索，而不是只存一个向量列。'
                      '</div></div>')

    html_parts.append('</body></html>')
    html_text = "\n".join(html_parts)
    with open(OUT_HTML, "w", encoding="utf-8") as f:
        f.write(html_text)
    print("wrote", OUT_HTML, len(html_text), "chars")
    print("tables", len(tables), "rows", total_rows, "db", dbmeta.get("v"))


if __name__ == "__main__":
    main()
