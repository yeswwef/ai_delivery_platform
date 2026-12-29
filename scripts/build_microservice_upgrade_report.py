# -*- coding: utf-8 -*-
"""生成《真香外卖项目微服务升级调研与实施建议报告》DOCX + 配图。"""
from __future__ import annotations

import os
from pathlib import Path

from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.table import WD_ALIGN_VERTICAL, WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(r"D:\ai_delivery_platform")
OUT_DIR = ROOT / "docs" / "reports"
ASSET_DIR = OUT_DIR / "assets" / "microservice_report"
DOCX_PATH = OUT_DIR / "真香外卖项目微服务升级调研与实施建议报告.docx"
PDF_PATH = OUT_DIR / "真香外卖项目微服务升级调研与实施建议报告.pdf"

ASSET_DIR.mkdir(parents=True, exist_ok=True)

# ---------- 配色 ----------
DARK_GREEN = "0B5D3B"
MID_GREEN = "17875B"
LIGHT_GREEN = "E9F4EE"
PALE_GREEN = "F4F8F5"
YELLOW = "F2B705"
LIGHT_YELLOW = "FFF6D8"
ORANGE = "D97706"
GRAY = "5B6B63"
DARK = "1F2D27"
RED = "B42318"
LIGHT_RED = "FCEDEC"
BLUE = "1F5FAF"
LIGHT_BLUE = "EAF2FC"
WHITE = "FFFFFF"

FONT_FILES = [
    r"C:\Windows\Fonts\msyh.ttc",
    r"C:\Windows\Fonts\msyhbd.ttc",
    r"C:\Windows\Fonts\simhei.ttf",
    r"C:\Windows\Fonts\simsun.ttc",
]


def pick_font(size: int = 24, bold: bool = False):
    candidates = [r"C:\Windows\Fonts\msyhbd.ttc"] if bold else []
    candidates += [r"C:\Windows\Fonts\msyh.ttc", r"C:\Windows\Fonts\simhei.ttf", r"C:\Windows\Fonts\simsun.ttc"]
    for c in candidates:
        if os.path.exists(c):
            try:
                return ImageFont.truetype(c, size)
            except Exception:
                continue
    return ImageFont.load_default()


def rr(draw, box, radius=18, fill=None, outline=None, width=2):
    draw.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)


def center_text(draw, box, text, font, fill="#1F2D27", spacing=6):
    lines = text.split("\n")
    heights = []
    for line in lines:
        bbox = draw.textbbox((0, 0), line, font=font)
        heights.append(bbox[3] - bbox[1])
    total = sum(heights) + spacing * (len(lines) - 1)
    y = box[1] + (box[3] - box[1] - total) / 2
    for line, h in zip(lines, heights):
        bbox = draw.textbbox((0, 0), line, font=font)
        w = bbox[2] - bbox[0]
        x = box[0] + (box[2] - box[0] - w) / 2
        draw.text((x, y), line, font=font, fill=fill)
        y += h + spacing


def arrow(draw, p1, p2, color="#4D6A5C", width=4, head=12):
    draw.line([p1, p2], fill=color, width=width)
    import math

    ang = math.atan2(p2[1] - p1[1], p2[0] - p1[0])
    a1 = ang + math.pi * 0.84
    a2 = ang - math.pi * 0.84
    pts = [
        p2,
        (p2[0] + head * math.cos(a1), p2[1] + head * math.sin(a1)),
        (p2[0] + head * math.cos(a2), p2[1] + head * math.sin(a2)),
    ]
    draw.polygon(pts, fill=color)


def build_current_arch():
    W, H = 1680, 940
    img = Image.new("RGB", (W, H), "#F7FAF8")
    d = ImageDraw.Draw(img)
    f_title = pick_font(40, True)
    f_section = pick_font(26, True)
    f_box = pick_font(23)
    f_small = pick_font(19)
    d.text((55, 36), "当前架构：一个后端单体，承载四端与全部 AI 能力", font=f_title, fill="#0B5D3B")
    d.text((57, 91), "真香外卖 · 2026-12-28 现状（Flyway V56）", font=f_small, fill="#5B6B63")

    # clients
    clients = [
        ("用户端 H5", "uni-app / 静态页 /user/"),
        ("商家端", "Vue2 + Element UI /"),
        ("平台端", "原生 JS SPA /platform/"),
        ("骑手端 H5", "uni-app /rider/"),
    ]
    cy = 170
    for i, (name, sub) in enumerate(clients):
        y = cy + i * 120
        rr(d, (55, y, 325, y + 88), 16, fill="#FFFFFF", outline="#B8D6C6", width=2)
        center_text(d, (55, y + 12, 325, y + 48), name, f_box)
        center_text(d, (55, y + 48, 325, y + 80), sub, f_small, fill="#5B6B63")
        arrow(d, (332, y + 44), (438, 390), color="#6E8C7C", width=3)

    # nginx
    rr(d, (445, 285, 660, 505), 20, fill="#FFF5D6", outline="#E7B600", width=3)
    center_text(d, (460, 300, 645, 360), "Nginx :80", f_section)
    center_text(d, (458, 360, 650, 490), "静态资源托管\n/api 反向代理\n/ws、SSE 代理\n/upload 代理", f_small)
    arrow(d, (665, 395), (735, 395), color="#A46D00", width=4)

    # monolith
    bx1, by1, bx2, by2 = 742, 150, 1230, 780
    rr(d, (bx1, by1, bx2, by2), 22, fill="#FFFFFF", outline="#0B5D3B", width=4)
    center_text(d, (bx1, 168, bx2, 218), "Spring Boot 单体（sky-take-out）", f_section, fill="#0B5D3B")
    center_text(d, (bx1, 218, bx2, 252), "Java 17 · Spring Boot 3.5.15 · MyBatis · Spring AI 1.1.8", f_small, fill="#5B6B63")

    mods = [
        ("认证与权限", "JWT ×3 / RBAC +\nDataScopeService"),
        ("门店与商品", "商户 / 门店 / 菜品 /\n套餐 / 分类 / 优惠券"),
        ("交易核心", "购物车 / 订单 / 支付(模拟) /\n退款 / 团购核销"),
        ("履约与派单", "V47/V48 骑手 /\nWAIT_CALL→PENDING /\n补偿"),
        ("AI 管家与参谋", "路由 / 工具 / RAG /\n多 Agent / Judge /\n评测 / 审批"),
        ("人工客服", "V51–V54 工单 /\nWebSocket / 超时 /\n分配范围 / 质检"),
        ("报表与评价", "工作台 / 统计 /\n评价 / 审计"),
        ("定时任务与事件", "@Scheduled ×N /\noutbox_event（未使用）"),
    ]
    for i, (t, sub) in enumerate(mods):
        col, row = i % 2, i // 2
        x1 = 770 + col * 225
        y1 = 268 + row * 106
        rr(d, (x1, y1, x1 + 205, y1 + 88), 12, fill="#F2F8F4", outline="#BFD9C9", width=2)
        center_text(d, (x1, y1 + 6, x1 + 205, y1 + 37), t, pick_font(20, True), fill="#145B3E")
        center_text(d, (x1, y1 + 39, x1 + 205, y1 + 84), sub, pick_font(15), fill="#4F6258")
        y1 += 0
    d.text((775, 712), "所有模块共用同一进程、同一 MySQL、同一事务边界", font=pick_font(20), fill="#5B6B63")
    d.text((775, 744), "优点：部署简单、事务好控制、跨模块查询方便", font=f_small, fill="#5B6B63")

    # data
    data = [
        ("MySQL 8（外置 VM）", "192.168.40.133:3306\n订单 / 菜单 / 用户 / AI / 客服", 150),
        ("Redis 7", "营业状态 / 缓存 / GEO / 会话辅助", 285),
        ("Qdrant + Ollama", "知识向量（1024 维）\n本地 embedding", 420),
        ("DeepSeek API", "对话 / 工具补全 / Judge\n外部模型", 555),
    ]
    for name, sub, y in data:
        rr(d, (1295, y, 1615, y + 108), 14, fill="#FFFFFF", outline="#C7C7C7", width=2)
        center_text(d, (1305, y + 8, 1605, y + 45), name, pick_font(22, True), fill="#1F2D27")
        center_text(d, (1305, y + 46, 1605, y + 100), sub, pick_font(16), fill="#5B6B63")
        arrow(d, (1235, 445 if y == 150 else 430), (1290, y + 54), color="#8DA79A", width=3)

    d.text((55, 882), "结论：单体不是错误；它是真香外卖当前阶段最稳的基线，也是微服务演进的起点。", font=pick_font(22), fill="#0B5D3B")
    img.save(ASSET_DIR / "current_arch.png")


def build_target_arch():
    W, H = 1820, 1100
    img = Image.new("RGB", (W, H), "#F7FAF8")
    d = ImageDraw.Draw(img)
    f_title = pick_font(40, True)
    f_small = pick_font(19)
    f_box = pick_font(22, True)
    f_sub = pick_font(17)
    d.text((55, 30), "目标架构：渐进式微服务（本报告推荐方案）", font=f_title, fill="#0B5D3B")
    d.text((57, 82), "不是一次拆完，而是保留交易强一致域，先拆边缘、先上治理、先补可观测", font=f_small, fill="#5B6B63")

    # clients row
    clients = ["用户端 H5", "商家端", "平台端", "骑手端 H5"]
    for i, c in enumerate(clients):
        x = 55 + i * 250
        rr(d, (x, 128, x + 215, 184), 12, fill="#FFFFFF", outline="#B8D6C6", width=2)
        center_text(d, (x, 128, x + 215, 184), c, pick_font(20, True))
        arrow(d, (x + 108, 190), (345 + i * 30, 244), color="#7D9488", width=2)

    # nginx/gateway
    rr(d, (55, 245, 270, 330), 14, fill="#FFF5D6", outline="#E7B600", width=3)
    center_text(d, (55, 245, 270, 330), "Nginx\n静态页 + 统一入口", f_sub)
    rr(d, (330, 245, 760, 330), 14, fill="#0B5D3B", outline="#0B5D3B", width=3)
    center_text(d, (340, 252, 750, 323), "Spring Cloud Gateway\n路由 / 鉴权前置 / 限流 / 日志 / WS & SSE 代理", pick_font(19, True), fill="#FFFFFF")
    arrow(d, (275, 287), (328, 287), color="#8C7A00", width=3)

    # nginx to gw note; right side nacos
    rr(d, (1370, 120, 1755, 330), 14, fill="#EAF2FC", outline="#1F5FAF", width=2)
    center_text(d, (1385, 128, 1740, 168), "Nacos（注册中心 + 配置中心）", pick_font(20, True), fill="#1F5FAF")
    center_text(d, (1385, 168, 1740, 325), "服务注册与发现\n统一配置 / 环境隔离\n心跳健康检查\n（Gateway 从 lb:// 获取实例）", f_sub, fill="#244463")

    # services
    svcs = [
        ("auth-service", "用户/商家/骑手/平台\n三套 JWT 签发\nRBAC + 权限定义\nToken version", 55),
        ("trade-service\n（核心交易域）", "商户/门店/菜单/套餐\n购物车/订单/券/退款\n数据范围校验\n本地强事务", 335),
        ("fulfillment-service", "骑手/任务/派单\nWAIT_CALL→PENDING\n收入/补偿/异常\n（可后拆）", 615),
        ("ai-service", "AI 管家 / 参谋\nRAG + Qdrant\n工具调用 / 多 Agent\nJudge / 评测", 895),
        ("support-service", "人工客服工单\nWebSocket 会话\n队列/转接/超时\n质检/评价", 1175),
    ]
    for title, sub, x in svcs:
        rr(d, (x, 395, x + 250, 575), 14, fill="#FFFFFF", outline="#7FAF95", width=3)
        center_text(d, (x, 405, x + 250, 470), title, pick_font(18, True), fill="#0B5D3B")
        center_text(d, (x, 475, x + 250, 570), sub, pick_font(15), fill="#4F6258")
        arrow(d, (545, 330), (x + 125, 392), color="#7D9488", width=2)

    # data layer row
    rr(d, (55, 650, 455, 800), 14, fill="#F2F8F4", outline="#B8D6C6", width=2)
    center_text(d, (65, 658, 445, 700), "MySQL 8（每服务独立 schema）", pick_font(20, True), fill="#0B5D3B")
    center_text(d, (65, 700, 445, 795), "auth / trade / fulfillment /\nai / support 各自表集合\n禁止跨 schema JOIN\nFlyway 独立迁移", f_sub, fill="#4F6258")
    rr(d, (480, 650, 860, 800), 14, fill="#F2F8F4", outline="#B8D6C6", width=2)
    center_text(d, (490, 658, 850, 700), "Redis 7", pick_font(20, True), fill="#0B5D3B")
    center_text(d, (490, 700, 850, 795), "缓存 / 营业状态 / GEO\nWS 广播（Pub/Sub）\n幂等辅助 / 分布式锁", f_sub, fill="#4F6258")
    rr(d, (885, 650, 1220, 800), 14, fill="#F2F8F4", outline="#B8D6C6", width=2)
    center_text(d, (895, 658, 1210, 700), "Qdrant + Ollama", pick_font(20, True), fill="#0B5D3B")
    center_text(d, (895, 700, 1210, 795), "知识向量 1024 维\n本地 embedding\n仅 ai-service 访问", f_sub, fill="#4F6258")
    rr(d, (1245, 650, 1600, 800), 14, fill="#FFF6D8", outline="#E7B600", width=2)
    center_text(d, (1255, 658, 1590, 700), "RabbitMQ（事件总线）", pick_font(20, True), fill="#8A5A00")
    center_text(d, (1255, 700, 1590, 795), "订单/退款/履约事件\nOutbox → 可靠投递\n延迟队列 / 死信队列\n消费者幂等", f_sub, fill="#6A4C00")
    for x in (250, 670, 1050, 1420):
        arrow(d, (x, 578), ((x + x + 90) / 2, 648), color="#8DA79A", width=2)

    # bottom governance strip
    rr(d, (55, 850, 1755, 1025), 14, fill="#EAF2FC", outline="#7EA6DD", width=2)
    center_text(d, (70, 858, 1740, 900), "统一治理层（贯穿所有服务）", pick_font(22, True), fill="#1F5FAF")
    center_text(
        d,
        (70, 905, 1740, 1015),
        "可观测性：Actuator + Micrometer + Prometheus + Grafana + SkyWalking / OpenTelemetry + 结构化日志\n"
        "安全：Gateway 统一验 JWT；内部调用带短时签名与数据范围上下文；每个服务再做权限/DataScope 校验\n"
        "CI/CD：Docker Compose（先）→ GitHub Actions / GHCR / K8s（可选）；测试：JUnit + Testcontainers + Playwright + k6",
        pick_font(17),
        fill="#27466B",
        spacing=12,
    )
    d.text((55, 1055), "推荐推进：治理层 → AI 独立 → Support/异步 → 可选拆履约；交易核心（订单/券/退款）保持同服务。", font=pick_font(19), fill="#0B5D3B")
    img.save(ASSET_DIR / "target_arch.png")


def build_roadmap():
    W, H = 1780, 470
    img = Image.new("RGB", (W, H), "#F7FAF8")
    d = ImageDraw.Draw(img)
    f_title = pick_font(36, True)
    f_phase = pick_font(24, True)
    f_sub = pick_font(18)
    d.text((55, 30), "实施路线图：先稳、后拆、再深", font=f_title, fill="#0B5D3B")
    phases = [
        ("阶段 0", "基线与模块边界", "1~2 天\ntag / 测试基线\n模块划分文档", "#E9F4EE"),
        ("阶段 1", "模块化单体", "3~5 天\n包结构与 Facade\nArchUnit 约束\n业务行为不变", "#E9F4EE"),
        ("阶段 2", "网关 + Nacos", "3~5 天\nGateway\n注册配置中心\n路由兼容", "#FFF6D8"),
        ("阶段 3", "AI 服务独立", "1~2 周\n独立部署\nFeign 工具接口\nQdrant 归属 AI", "#EAF2FC"),
        ("阶段 4", "客服 + 异步", "1~2 周\nRabbitMQ+Outbox\nRedis Pub/Sub\n多实例 WS", "#EAF2FC"),
        ("阶段 5", "可观测/可选拆分", "1~2 周\nPrometheus/Grafana\nSkyWalking\n可选拆履约", "#F0F4F7"),
    ]
    x = 55
    bw = 235
    gap = 46
    for i, (phase, title, sub, fill) in enumerate(phases):
        x1 = x + i * (bw + gap)
        rr(d, (x1, 135, x1 + bw, 360), 16, fill=fill, outline="#B8C9BF", width=2)
        center_text(d, (x1, 145, x1 + bw, 178), phase, pick_font(20, True), fill="#0B5D3B")
        center_text(d, (x1, 180, x1 + bw, 232), title, pick_font(18, True), fill="#1F2D27")
        center_text(d, (x1, 236, x1 + bw, 350), sub, pick_font(15), fill="#5B6B63", spacing=8)
        if i < len(phases) - 1:
            arrow(d, (x1 + bw + 4, 247), (x1 + bw + gap - 6, 247), color="#7D9488", width=3)
    d.text((55, 404), "说明：若只是个人演示/面试项目，推荐做到阶段 3 或 4；阶段 5 的履约拆分与生产化可按时间取舍。", font=f_sub, fill="#5B6B63")
    img.save(ASSET_DIR / "roadmap.png")


build_current_arch()
build_target_arch()
build_roadmap()

# ==================== DOCX helpers ====================


def shade(cell, color: str):
    tcPr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), color)
    tcPr.append(shd)


def set_cell_margins(cell, top=70, start=100, bottom=70, end=100):
    tcPr = cell._tc.get_or_add_tcPr()
    tcMar = tcPr.find(qn("w:tcMar"))
    if tcMar is None:
        tcMar = OxmlElement("w:tcMar")
        tcPr.append(tcMar)
    for tag, val in (("top", top), ("start", start), ("bottom", bottom), ("end", end)):
        el = tcMar.find(qn(f"w:{tag}"))
        if el is None:
            el = OxmlElement(f"w:{tag}")
            tcMar.append(el)
        el.set(qn("w:w"), str(val))
        el.set(qn("w:type"), "dxa")


def set_cell_width(cell, cm_width):
    cell.width = Cm(cm_width)


def style_run(run, size=10.5, bold=False, color=None, font="Microsoft YaHei", italic=False):
    run.font.name = font
    run._element.rPr.rFonts.set(qn("w:eastAsia"), font)
    run.font.size = Pt(size)
    run.font.bold = bold
    run.italic = italic
    if color:
        run.font.color.rgb = RGBColor.from_string(color)


def add_h1(doc, text):
    p = doc.add_heading(level=1)
    r = p.add_run(text)
    style_run(r, size=18, bold=True, color=DARK_GREEN)
    pPr = p._p.get_or_add_pPr()
    pBdr = OxmlElement("w:pBdr")
    bottom = OxmlElement("w:bottom")
    bottom.set(qn("w:val"), "single")
    bottom.set(qn("w:sz"), "16")
    bottom.set(qn("w:space"), "4")
    bottom.set(qn("w:color"), YELLOW)
    pBdr.append(bottom)
    pPr.append(pBdr)
    p.paragraph_format.space_before = Pt(6)
    p.paragraph_format.space_after = Pt(8)
    p.paragraph_format.keep_with_next = True
    return p


def add_h2(doc, text):
    p = doc.add_heading(level=2)
    r = p.add_run(text)
    style_run(r, size=13.5, bold=True, color=DARK_GREEN)
    p.paragraph_format.space_before = Pt(10)
    p.paragraph_format.space_after = Pt(4)
    p.paragraph_format.keep_with_next = True
    return p


def add_h3(doc, text):
    p = doc.add_heading(level=3)
    r = p.add_run(text)
    style_run(r, size=11.5, bold=True, color=MID_GREEN)
    p.paragraph_format.space_before = Pt(8)
    p.paragraph_format.space_after = Pt(2)
    p.paragraph_format.keep_with_next = True
    return p


def add_md_runs(p, text, size=10.5, color=DARK, bold=False):
    parts = str(text).split("**")
    for i, part in enumerate(parts):
        if not part:
            continue
        r = p.add_run(part)
        style_run(r, size=size, bold=(bold or i % 2 == 1), color=color)


def add_para(doc, text, size=10.5, color=None, bold=False, space_after=4, indent=0):
    p = doc.add_paragraph()
    add_md_runs(p, text, size=size, color=color or DARK, bold=bold)
    p.paragraph_format.space_after = Pt(space_after)
    p.paragraph_format.line_spacing = 1.32
    if indent:
        p.paragraph_format.left_indent = Cm(indent)
    return p


def add_rich_para(doc, parts, size=10.5, space_after=4):
    """parts: list of (text, bold, color)"""
    p = doc.add_paragraph()
    for text, bold, color in parts:
        r = p.add_run(text)
        style_run(r, size=size, bold=bold, color=color)
    p.paragraph_format.space_after = Pt(space_after)
    p.paragraph_format.line_spacing = 1.32
    return p


def add_bullets(doc, items, level=0):
    for item in items:
        p = doc.add_paragraph(style="List Bullet")
        if isinstance(item, tuple):
            lead, rest = item
            add_md_runs(p, lead, size=10.5, color=DARK, bold=True)
            add_md_runs(p, rest, size=10.5, color=DARK)
        else:
            add_md_runs(p, item, size=10.5, color=DARK)
        p.paragraph_format.space_after = Pt(2)
        p.paragraph_format.line_spacing = 1.28
        if level:
            p.paragraph_format.left_indent = Cm(0.75 + level * 0.75)
    return


def add_numbered(doc, items):
    for i, item in enumerate(items, 1):
        p = doc.add_paragraph()
        r = p.add_run(f"{i}. ")
        style_run(r, size=10.5, color=DARK)
        add_md_runs(p, item, size=10.5, color=DARK)
        p.paragraph_format.left_indent = Cm(0.75)
        p.paragraph_format.first_line_indent = Cm(-0.55)
        p.paragraph_format.space_after = Pt(2)
        p.paragraph_format.line_spacing = 1.28


def add_callout(doc, title, body, tone="green", title_color=None):
    bg = LIGHT_GREEN if tone == "green" else (LIGHT_YELLOW if tone == "yellow" else (LIGHT_RED if tone == "red" else LIGHT_BLUE))
    border = DARK_GREEN if tone == "green" else (YELLOW if tone == "yellow" else (RED if tone == "red" else BLUE))
    t = doc.add_table(rows=1, cols=1)
    t.alignment = WD_TABLE_ALIGNMENT.CENTER
    cell = t.cell(0, 0)
    set_cell_width(cell, 16.8)
    shade(cell, bg)
    set_cell_margins(cell, top=100, bottom=100, start=140, end=140)
    p = cell.paragraphs[0]
    p.paragraph_format.space_after = Pt(2)
    r = p.add_run(title)
    style_run(r, size=10.5, bold=True, color=title_color or DARK_GREEN)
    p2 = cell.add_paragraph()
    p2.paragraph_format.space_after = Pt(0)
    add_md_runs(p2, body, size=10, color=DARK)
    spacer = doc.add_paragraph()
    spacer.paragraph_format.space_after = Pt(3)
    spacer.paragraph_format.space_before = Pt(0)


def add_code(doc, code, font_size=8.5):
    t = doc.add_table(rows=1, cols=1)
    t.alignment = WD_TABLE_ALIGNMENT.CENTER
    cell = t.cell(0, 0)
    set_cell_width(cell, 16.8)
    shade(cell, "F4F5F4")
    set_cell_margins(cell, top=80, bottom=80, start=120, end=120)
    p = cell.paragraphs[0]
    p.paragraph_format.space_after = Pt(0)
    p.paragraph_format.line_spacing = 1.08
    lines = code.strip("\n").split("\n")
    for idx, line in enumerate(lines):
        r = p.add_run(line)
        style_run(r, size=font_size, color="2B3A32", font="Consolas")
        if idx < len(lines) - 1:
            r.add_break()
    sp = doc.add_paragraph()
    sp.paragraph_format.space_after = Pt(2)


def add_table(doc, headers, rows, widths, font_size=8.8, header_size=8.8, align_center_cols=None):
    align_center_cols = align_center_cols or []
    t = doc.add_table(rows=len(rows) + 1, cols=len(headers))
    t.style = "Table Grid"
    t.alignment = WD_TABLE_ALIGNMENT.CENTER
    t.autofit = False
    # header
    hdr = t.rows[0]
    trPr = hdr._tr.get_or_add_trPr()
    tblHeader = OxmlElement("w:tblHeader")
    tblHeader.set(qn("w:val"), "true")
    trPr.append(tblHeader)
    for i, h in enumerate(headers):
        cell = hdr.cells[i]
        cell.width = Cm(widths[i])
        shade(cell, DARK_GREEN)
        set_cell_margins(cell)
        p = cell.paragraphs[0]
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        p.paragraph_format.space_after = Pt(0)
        r = p.add_run(h)
        style_run(r, size=header_size, bold=True, color=WHITE)
    for ridx, row in enumerate(rows, 1):
        tr = t.rows[ridx]
        trPr2 = tr._tr.get_or_add_trPr()
        cantSplit = OxmlElement("w:cantSplit")
        trPr2.append(cantSplit)
        for cidx, val in enumerate(row):
            cell = tr.cells[cidx]
            cell.width = Cm(widths[cidx])
            set_cell_margins(cell)
            if ridx % 2 == 0:
                shade(cell, PALE_GREEN)
            p = cell.paragraphs[0]
            p.paragraph_format.space_after = Pt(0)
            p.paragraph_format.line_spacing = 1.18
            if cidx in align_center_cols:
                p.alignment = WD_ALIGN_PARAGRAPH.CENTER
            # support **bold** minimal
            text = str(val)
            if "**" in text and text.count("**") >= 2:
                parts = text.split("**")
                for j, part in enumerate(parts):
                    if not part:
                        continue
                    r = p.add_run(part)
                    style_run(r, size=font_size, bold=(j % 2 == 1), color=DARK)
            else:
                r = p.add_run(text)
                style_run(r, size=font_size, color=DARK)
    sp = doc.add_paragraph()
    sp.paragraph_format.space_after = Pt(3)
    return t


def add_caption(doc, text):
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = p.add_run(text)
    style_run(r, size=8.5, color=GRAY, italic=True)
    p.paragraph_format.space_after = Pt(8)
    return p


def add_image(doc, path, width_cm=16.3, caption=None):
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_after = Pt(2)
    run = p.add_run()
    run.add_picture(str(path), width=Cm(width_cm))
    if caption:
        add_caption(doc, caption)


def add_field(paragraph, instr):
    run = paragraph.add_run()
    fldChar1 = OxmlElement("w:fldChar")
    fldChar1.set(qn("w:fldCharType"), "begin")
    instrText = OxmlElement("w:instrText")
    instrText.set(qn("xml:space"), "preserve")
    instrText.text = instr
    fldChar2 = OxmlElement("w:fldChar")
    fldChar2.set(qn("w:fldCharType"), "separate")
    t = OxmlElement("w:t")
    t.text = "1"
    fldChar3 = OxmlElement("w:fldChar")
    fldChar3.set(qn("w:fldCharType"), "end")
    run._r.append(fldChar1)
    run._r.append(instrText)
    run._r.append(fldChar2)
    run._r.append(t)
    run._r.append(fldChar3)


# ==================== 文档搭建 ====================
doc = Document()

section = doc.sections[0]
section.page_width = Cm(21.0)
section.page_height = Cm(29.7)
section.top_margin = Cm(2.0)
section.bottom_margin = Cm(1.8)
section.left_margin = Cm(2.0)
section.right_margin = Cm(2.0)
section.header_distance = Cm(0.9)
section.footer_distance = Cm(0.9)
section.different_first_page_header_footer = True

# Normal style
normal = doc.styles["Normal"]
normal.font.name = "Microsoft YaHei"
normal._element.rPr.rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")
normal.font.size = Pt(10.5)
normal.font.color.rgb = RGBColor.from_string(DARK)
normal.paragraph_format.line_spacing = 1.32
normal.paragraph_format.space_after = Pt(4)

for i in range(1, 4):
    st = doc.styles[f"Heading {i}"]
    st.font.name = "Microsoft YaHei"
    st._element.rPr.rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")

# header
hdr = section.header
hp = hdr.paragraphs[0]
hp.alignment = WD_ALIGN_PARAGRAPH.RIGHT
hr = hp.add_run("真香外卖 · 微服务升级调研与实施建议报告")
style_run(hr, size=8.5, color=GRAY)
# bottom border for header
pPr = hp._p.get_or_add_pPr()
pBdr = OxmlElement("w:pBdr")
bottom = OxmlElement("w:bottom")
bottom.set(qn("w:val"), "single")
bottom.set(qn("w:sz"), "4")
bottom.set(qn("w:space"), "2")
bottom.set(qn("w:color"), "C9D8CE")
pBdr.append(bottom)
pPr.append(pBdr)

# footer
ftr = section.footer
fp = ftr.paragraphs[0]
fp.alignment = WD_ALIGN_PARAGRAPH.CENTER
r0 = fp.add_run("真香外卖项目 · 微服务升级报告  |  第 ")
style_run(r0, size=8.5, color=GRAY)
add_field(fp, "PAGE")
r1 = fp.add_run(" 页 / 共 ")
style_run(r1, size=8.5, color=GRAY)
add_field(fp, "NUMPAGES")
r2 = fp.add_run(" 页")
style_run(r2, size=8.5, color=GRAY)

# ---------------- 封面 ----------------
cover_tbl = doc.add_table(rows=1, cols=1)
cover_tbl.alignment = WD_TABLE_ALIGNMENT.CENTER
cell = cover_tbl.cell(0, 0)
cell.width = Cm(17.0)
shade(cell, DARK)
set_cell_margins(cell, top=650, bottom=650, start=420, end=420)

p = cell.paragraphs[0]
p.paragraph_format.space_before = Pt(20)
p.paragraph_format.space_after = Pt(24)
r = p.add_run("TECHNICAL REPORT  ·  2026")
style_run(r, size=10, bold=True, color="F2C14E")

for text, size, color, after in [
    ("真香外卖项目", 30, "FFFFFF", 6),
    ("微服务升级调研与实施建议报告", 29, "FFFFFF", 24),
    ("从零理解微服务  ·  常用技术全景  ·  面向本项目的渐进式演进方案", 13, "D9EADF", 12),
    ("不为了微服务而微服务：保留交易强一致域，先治理、先边界、先可观测。", 10.5, "BFD6C7", 50),
    ("项目仓库：https://github.com/yeswwef/ai_delivery_platform", 9.5, "D9EADF", 4),
    ("文档版本：v1.0        编写日期：2026-12-28        适用对象：微服务零基础 / 项目维护者", 9.5, "D9EADF", 0),
]:
    pp = cell.add_paragraph()
    pp.paragraph_format.space_after = Pt(after)
    rr = pp.add_run(text)
    style_run(rr, size=size, bold=(size >= 29), color=color)

# cover metadata table
sp = doc.add_paragraph()
sp.paragraph_format.space_before = Pt(14)
sp.paragraph_format.space_after = Pt(0)

meta = doc.add_table(rows=4, cols=2)
meta.alignment = WD_TABLE_ALIGNMENT.CENTER
meta.style = "Table Grid"
rows = [
    ("文档定位", "微服务入门科普 + 本项目的微服务可行性分析与渐进式实施方案"),
    ("项目现状", "真香外卖（四端一后端 + AI 管家/参谋/RAG/多 Agent + 人工客服；Spring Boot 3.5.15；Flyway V56）"),
    ("阅读方式", "第 0–1 章建立概念；第 2–4 章看项目落地；第 5–6 章看风险与学习路线；附录可当工具字典"),
    ("重要声明", "文中工具版本与时长均为方案建议；涉及依赖升级请以官方兼容矩阵与实测结果为准；本报告不修改项目代码"),
]
for i, (k, v) in enumerate(rows):
    c1, c2 = meta.rows[i].cells
    c1.width = Cm(3.1)
    c2.width = Cm(13.7)
    shade(c1, LIGHT_GREEN)
    set_cell_margins(c1)
    set_cell_margins(c2)
    r1 = c1.paragraphs[0].add_run(k)
    style_run(r1, size=9.5, bold=True, color=DARK_GREEN)
    r2 = c2.paragraphs[0].add_run(v)
    style_run(r2, size=9.5, color=DARK)

# ---------------- 阅读地图与一页结论 ----------------
doc.add_page_break()
add_h1(doc, "阅读地图与一页结论")
add_para(doc, "这份报告回答三个问题：第一，微服务到底是什么（把读者当作完全零基础）；第二，微服务世界常用哪些技术和工具，它们各自解决什么问题；第三，真香外卖这个项目应该怎么升级、分几步、每步做到什么程度。")
add_callout(doc, "一页结论（先看这里）",
            "① 微服务不是把代码按 Controller/Service 或 Maven 模块拆开，而是按业务边界拆成可独立部署、独立持有数据、独立演进的服务；"
            "② 对真香外卖，不建议一次性全拆：先模块化单体，再上 Gateway + Nacos 做治理层，然后只拆 AI 服务，随后拆 Support 服务并补齐 RabbitMQ/Outbox，最后按需拆履约；"
            "③ 交易强一致核心（订单、购物车、优惠券、退款）应留在同一个 trade 服务内；跨服务动作走本地事务 + Outbox + MQ + 幂等消费；"
            "④ 推荐主线技术：Spring Cloud Gateway + Nacos + OpenFeign + Resilience4j + RabbitMQ + Redis Pub/Sub + Prometheus/Grafana + SkyWalking/OTel + Docker Compose/GitHub Actions；"
            "⑤ Sentinel、Seata、RocketMQ、K8s 属于了解与进阶选项，不应在第一阶段堆满。")

add_h2(doc, "本报告怎么读")
add_table(
    doc,
    ["章节", "你会学到什么", "建议阅读方式"],
    [
        ["第 0 章 微服务入门", "生活化类比、单体/SOA/微服务对比、常见误区、适用场景", "零基础先读，约 10 分钟"],
        ["第 1 章 技术全景", "网关、注册配置、Feign、熔断、MQ、分布式事务、可观测、容器等完整解说", "配合工具表反复查"],
        ["第 2 章 项目现状", "真香外卖当前架构、已有基础、拆分痛点和风险", "结合自己的代码看"],
        ["第 3 章 目标架构", "服务边界、数据归属、通信矩阵、一致性场景", "报告方案核心"],
        ["第 4 章 技术与计划", "选型对比、阶段计划、验收标准、伪代码与配置示意", "真正落地时照着做"],
        ["第 5–6 章 风险与学习", "避坑清单、权限与数据隔离、学习路径、面试问答", "动手前必读"],
        ["附录", "术语表、工具速查、迁移检查表", "随时翻查"],
    ],
    widths=[3.0, 9.2, 4.6],
)
add_para(doc, "注：本报告以 2026-12-28 的项目现状为基准（Flyway 最新 V56，已完成 AI 数据层第 1/2/3/4 项、多租户隔离、V51–V54 人工客服、AI 评测 225 题等）。文中“当前”如未特别说明，均指该日期状态。", size=9.5, color=GRAY)

# ---------------- 第 0 章 ----------------
add_h1(doc, "第 0 章 微服务小白入门：先把概念讲透")
add_h2(doc, "0.1 从一个订单说起：单体里的“一条龙”")
add_para(doc, "想象一位用户在真香外卖 H5 点了一份牛蛙。在现在的单体后端里，这件事大概经过这些步骤：校验登录 → 读门店/菜品/套餐 → 改购物车 → 计算优惠券 → 写 orders 和 order_detail → 清空购物车 → 写一条幂等记录。它们大多在同一个 Spring Boot 进程里，甚至同一个数据库事务中完成；出错了可以一起回滚。")
add_para(doc, "如果有一天把“用户服务、菜品服务、订单服务、优惠券服务、购物车服务”各做成一个独立进程，再来看同一件事：每一步都变成一次网络调用（HTTP、RPC 或消息），某一步超时、返回失败或中间进程重启，就会产生半成功状态。于是我们需要网关、注册中心、消息队列、重试、幂等、分布式事务等一整套东西。这就是微服务的好处与代价来源。")

add_h2(doc, "0.2 生活比喻：大酒楼、模块化大酒楼、美食广场")
add_para(doc, "**单体应用**像一家大酒楼：一个厨房、一本总账、一批员工，做什么菜都在里面。开业简单、配合默契，但人多时厨房乱、某个档口出事全店都受影响，想单独扩大烤鱼档口也不行。")
add_para(doc, "**模块化单体**像酒楼内部明确分成热菜部、凉菜部、点心部、收银台：还在同一栋楼、同一个老板、同一本营业执照，但每个部门有自己的负责人和接口，不越界操作别人的食材。它仍然是单体，可是比一团乱麻好维护，未来要拆出去也容易。")
add_para(doc, "**微服务**像一座美食广场：里面有很多独立店铺，各自收银、各自进货、各自营业、各自装修。美食广场的统一前台相当于网关；物业公告板相当于注册中心和配置中心；每个店铺有独立小仓库，相当于独立数据库；顾客要访问不同店，要经过公共通道，也就是网络调用。这样安排的效果是：任何一家店暂停营业，其他店照常做生意；哪家店客流大就单独扩；但物业必须协调好交通、垃圾、消防、对账，否则比大酒楼更乱。")
add_callout(doc, "小白最容易记错的一点",
            "微服务不是“把项目拆成多个 Maven 模块”或“多写几个 Controller”。真正的分界线是：能不能独立部署、独立扩容、独立维护数据、独立发布，以及团队能不能围绕业务边界负责到底。")

add_h2(doc, "0.3 单体、SOA、微服务的区别")
add_table(
    doc,
    ["形态", "部署方式", "数据", "通信", "适合场景"],
    [
        ["单体 Monolith", "一个进程/一个包", "通常一个库", "进程内方法调用", "初期、小团队、需求未定、要求快速交付"],
        ["模块化单体 Modular Monolith", "仍为一个进程", "通常一个库，模块内表边界清晰", "模块 Facade 接口", "正在验证业务、准备未来拆分；本项目推荐先做"],
        ["SOA（传统）", "多个服务 + 企业服务总线 ESB", "共享总线/若干系统", "SOAP / ESB 重治理", "传统企业系统集成"],
        ["微服务 Microservices", "多个独立部署单元", "每服务数据自治", "HTTP/RPC/MQ 轻量通信", "多团队、多业务域、独立伸缩/发布需求明确"],
    ],
    widths=[3.1, 3.4, 3.4, 3.2, 3.7],
)
add_para(doc, "SOA 与微服务的区别，可以简单理解为：SOA 强调“通过企业总线把大系统集成起来”，往往比较重；微服务强调“按业务边界拆小、独立部署、去中心化数据”，更轻、更强调团队自治和自动化运维。")

add_h2(doc, "0.4 微服务的五个硬特征")
add_numbered(doc, [
    "**围绕业务能力拆分**：按“交易、履约、AI、客服”等业务域，而不是按 Controller/Service/Mapper 技术层拆；一个服务应该能被一句话说清楚它在干什么。",
    "**独立运行、独立部署**：每个服务自己有启动入口、自己的进程/容器、自己的发布节奏；改客服服务不需要重新发布交易服务。",
    "**数据自治**：服务拥有自己的表和读写入口，别的服务只能通过 API 或事件访问，不能直接查它的库、不能跨服务 JOIN。",
    "**网络通信**：服务之间靠 HTTP/REST、RPC、消息队列交互；网络天然会出现延迟、超时、重试、重复消息，必须按远程调用的前提设计。",
    "**独立伸缩与故障隔离**：AI 服务吃 GPU/模型资源，可以单独加实例；它挂了不应该让下单失败（前端要有降级）。",
])
add_para(doc, "配套的“基础设施”也是硬要求：如果没有自动部署、监控、链路追踪、日志、配置管理，拆成多个服务只会把“编译运行一次”变成“每天救火”。所以微服务不是单纯的代码结构，而是组织、流程、技术与基础设施的系统工程。")

add_h2(doc, "0.5 五个常见误区")
add_bullets(doc, [
    ("误区一：微服务 = 多个模块。", "没有独立部署和独立数据边界的模块不是微服务，只是代码分包。"),
    ("误区二：按技术层分服务。", "用户 Controller 服务、用户 Service 服务、用户 Mapper 服务？这样拆服务会带来大量无意义的远程调用，是经典反模式。"),
    ("误区三：服务越细越好。", "把每个接口拆成一个服务只增加网络开销和运维成本；服务粒度应由业务边界和变更节奏决定。"),
    ("误区四：必须上 Kubernetes / Service Mesh / Seata。", "这些是规模化后的工具，小项目上它们属于过度设计；很多团队只用 Compose + 轻量注册中心就能跑得很好。"),
    ("误区五：微服务能自动解决性能与一致性问题。", "它反而让一致性和运维更复杂；性能要靠缓存、索引、异步与拆瓶颈，不能靠“拆”来魔法加速。"),
])

add_h2(doc, "0.6 微服务的收益与代价")
add_table(
    doc,
    ["维度", "带来的收益", "必须付出的代价"],
    [
        ["开发与交付", "服务独立发布，改动影响范围小；团队可以并行", "需要 API 契约、版本管理、联调；多仓库/多模块发布流程"],
        ["伸缩与性能", "热点服务单独扩容（如 AI/客服）", "网络调用增加延迟；要处理超时、重试、序列化、连接池"],
        ["可靠性", "故障隔离；可单独降级", "调用链变长；必须建设监控、追踪、熔断、告警、灾备"],
        ["数据", "每服务数据边界清晰，可独立演进", "不能跨库 JOIN；跨服务一致性、数据同步、对账成为难点"],
        ["技术选型", "每服务可独立选择语言/框架", "团队技术栈分散，运维与规范成本增加"],
        ["安全", "权限可按服务收敛", "身份传递、内部调用鉴权、密钥管理、数据范围传播变复杂"],
    ],
    widths=[3.0, 6.9, 6.9],
)

add_h2(doc, "0.7 什么时候不该用微服务")
add_para(doc, "如果满足以下多数情况，强行微服务大概率是负收益：只有 1–2 个开发者；业务边界还在剧烈变化；没有自动化测试和 CI/CD；没有监控与日志基础；系统规模只需要一台机器；团队没有容器和分布式经验。")
add_callout(doc, "对真香外卖的判断",
            "它目前是一个人开发/演示为主、业务完整但规模不大的项目。因此正确目标不是“尽可能多拆”，而是：通过模块化 + 小范围试点，理解并演示微服务的关键技术；把复杂度控制在一个人能维护的范围内。", tone="yellow")

# ---------------- 第 1 章 ----------------
add_h1(doc, "第 1 章 微服务常用技术全景与工具 ")
add_h2(doc, "1.1 先看一张图：一次请求怎么走")
add_para(doc, "把微服务系统想象成一座美食广场：顾客从统一正门进入（网关），前台的通讯录记录了每家店在哪（注册中心），公告板贴统一规则和营业设置（配置中心），每家店有自己仓库（数据库），有的操作要排队交给后厨异步处理（消息队列），物业监控各店的水电和客流（监控/链路）。")
add_table(
    doc,
    ["生活化角色", "技术组件", "在请求里的作用"],
    [
        ["统一前台", "API 网关 Gateway", "所有外部请求先到这里，再按路径转给服务；统一做登录校验、限流、日志、跨域"],
        ["通讯录", "注册中心 Registry", "服务启动时登记 IP/端口，调用方按服务名找到可用实例"],
        ["物业公告板", "配置中心 Config", "集中管理数据库地址、超时、开关等配置，避免到处改配置文件"],
        ["内部电话", "服务调用 OpenFeign / Dubbo", "一个服务调用另一个服务的接口"],
        ["电闸/保险丝", "熔断限流 Sentinel / Resilience4j", "某服务变慢或报错时快速失败、限流、降级，防止故障扩散"],
        ["传话后厨", "消息队列 RabbitMQ / RocketMQ", "不需要立刻等结果的活交给后台异步处理，重复尝试也能补偿"],
        ["公共账本", "数据库/缓存/搜索引擎", "各服务自己的存储；缓存、向量库按需独立"],
        ["物业监控", "Prometheus/Grafana/SkyWalking", "看指标、日志、调用链，找到问题在哪一环"],
        ["装修施工队", "Docker/Compose/K8s/CI-CD", "把每个服务打包、部署、升级、回滚"],
    ],
    widths=[2.8, 4.6, 9.4],
)

add_h2(doc, "1.2 网关 Gateway：系统的统一大门")
add_para(doc, "网关是外部请求进入微服务系统的唯一致命入口（也可以保留 Nginx 做静态资源和最外层入口）。前端只知道网关地址，不需要知道后面有几个服务、每个服务在哪台机器。")
add_para(doc, "**它主要做四件事：** ①路由：`/api/user/**` 转给用户/交易相关服务，`/api/admin/ai/**` 转给 AI 服务，`/api/admin/handoff/**` 转给客服服务；②安全前置：统一解析 JWT、拒绝未登录请求、加请求头或记录审计；③流量控制：限流、黑白名单、CORS；④协议适配：WebSocket、SSE 流式响应、文件上传等代理配置。")
add_para(doc, "**常见工具**：Spring Cloud Gateway（Spring 生态首选，基于 WebFlux 响应式；与 Spring Boot 应用要分成独立模块，不要把 WebFlux 和 MVC 混在一个服务）；Nginx（成熟反向代理，本项目已经用了，保留它做静态托管和入口）；Kong、APISIX、Traefik（更适合多语言/容器场景）。")
add_code(doc, """
# Spring Cloud Gateway 路由示意（Nacos 服务发现 + 路径重写）
spring:
  cloud:
    gateway:
      routes:
        - id: trade
          uri: lb://trade-service          # lb 表示从注册中心负载均衡
          predicates:
            - Path=/api/user/**,/api/admin/**   # 需要结合原路径重写规则
        - id: ai
          uri: lb://ai-service
          predicates:
            - Path=/api/user/ai/**,/api/admin/ai/**,/api/admin/copilot/**
""", font_size=8.5)
add_callout(doc, "本项目落地要点",
            "Nginx 继续负责 `html/sky`、`html/platform`、`html/user`、`html/rider` 等静态页面；把所有 `/api/`、`/ws/`、`/upload/` 转发给 Gateway，再由 Gateway 按业务路径路由到各个服务。这样前端页面和请求路径可以基本不变，拆分对前端几乎透明。", tone="green")

add_h2(doc, "1.3 注册中心与配置中心：Nacos / Eureka / Consul / Apollo")
add_para(doc, "**注册中心**解决“服务在哪”的问题。服务实例启动后主动注册，定时发送心跳；调用方按服务名拉取实例列表。实例挂掉后心跳停止被剔除。这样服务多实例、扩缩容都不需要人工改 IP 配置。常见工具：Nacos、Eureka、Consul、Zookeeper（Dubbo 生态）、K8s Service DNS。")
add_para(doc, "**配置中心**解决“配置放哪、怎么变”的问题：把数据库地址、开关、阈值、AI 模型参数放到配置中心，支持按环境（dev/prod）隔离和动态刷新；敏感信息仍应放环境变量/密钥系统，不要用明文配置。常见工具：Nacos Config、Apollo、Spring Cloud Config、云厂商配置管理。")
add_para(doc, "**怎么选：** Spring Boot 3 + Java 生态下，Nacos 是最省心的“注册+配置二合一”，中文资料多；Eureka 偏向传统 Spring Cloud Netflix，生态老化但概念清晰；Consul 多语言、强健康检查；Apollo 适合大公司复杂配置权限。对真香外卖，推荐 **Nacos**，并且先只用它做注册与少量配置，不要一上来把全部 `application.yml` 搬上去。")

add_h2(doc, "1.4 服务调用与负载均衡：OpenFeign / RestClient / Dubbo / gRPC")
add_para(doc, "**同步调用**是最直观的方式：A 服务需要 B 的数据，就发一个 HTTP 请求等待结果。Java 里常用 OpenFeign：只需定义一个接口 + 注解，Feign 帮你拼 URL、序列化 JSON、处理负载均衡和重试。也可以使用 Spring 6 的 RestClient/RestTemplate；性能敏感的场景可以考虑 Dubbo（RPC）或 gRPC（HTTP/2 + Protobuf）。")
add_para(doc, "**负载均衡**表示 B 有 3 个实例时，调用方按轮询/随机/最少连接等方式挑一个。Spring Cloud LoadBalancer 在客户端完成（客户端负载均衡）；Nginx/网关在服务端完成（服务端负载均衡）。")
add_code(doc, """
@FeignClient(name = "trade-service")
public interface TradeInternalClient {
    @GetMapping("/internal/orders/{id}")
    Result<OrderDTO> getOrder(@PathVariable("id") Long id,
                              @RequestHeader("X-Data-Scope") String scope);
}
""", font_size=8.5)
add_para(doc, "**注意**：远程调用不是本地方法。超时、重试、幂等、降级都要设计好。例如“提交订单”接口如果超时后自动重试，必须有幂等键（Idempotency-Key），否则可能重复下单。")

add_h2(doc, "1.5 熔断、限流、超时、重试与降级：Resilience4j / Sentinel")
add_para(doc, "微服务会放大故障：如果 AI 服务变慢，所有调用它的页面都可能卡住；如果支付/订单服务被打垮，前端用户会受影响。所以需要：")
add_bullets(doc, [
    ("超时 Timeout：", "给每个远程调用设定合理上限，超时就失败，不能无限等（例如 AI 工具查询 2 秒，AI 生成 30 秒）。"),
    ("重试 Retry：", "只对安全/幂等或可重复的查询做少量重试，写操作必须配合幂等键；否则越重试越糟。"),
    ("熔断 Circuit Breaker：", "连续失败超过阈值后，短时间内不再调用坏掉的服务，直接走降级；等它恢复再放行。"),
    ("限流 Rate Limiter：", "限制单位时间请求数，防止刷接口/流量尖峰拖垮系统。"),
    ("舱壁 Bulkhead：", "为不同下游分配独立线程/连接池，一个下游慢不会把主线程全部占满。"),
    ("降级 Fallback：", "服务不可用时返回兜底数据或提示，保证主流程可继续。AI 项目的裁判、检索、工具调用都应该有降级路径。"),
])
add_para(doc, "**工具对比**：Sentinel（阿里开源，控制台、流控规则、热点限流功能丰富，国内面试常见）；Resilience4j（Spring Boot 3 友好、轻量、容易单测）；Hystrix（老一代，已停止主要维护，不建议新项目用）。建议本项目主线用 **Resilience4j**；如果想演示控制台/限流规则，再补 Sentinel 也可以，但二选一为主，不要重复建设。")

add_h2(doc, "1.6 消息队列 MQ：把“必须等”的事变成“稍后办”")
add_para(doc, "MQ（Message Queue）是一个可靠的消息仓库：生产者把消息放进去，消费者按自己的速度取出来处理。典型用途：异步解耦（下单后通知履约/客服）、削峰填谷（促销高峰把请求排队处理）、重试/补偿（失败可重新投递）、事件驱动（一个事件多个订阅方）。")
add_table(
    doc,
    ["工具", "特点", "适用场合"],
    [
        ["RabbitMQ", "轻量、协议成熟、Exchange/Queue 概念直观，支持 ACK、死信队列、延迟消息插件", "业务事件、通知、中小规模系统；本项目推荐"],
        ["RocketMQ", "阿里系，高吞吐、事务消息、延迟队列强，Java 生态好", "电商交易、大规模业务消息"],
        ["Kafka", "超高吞吐、分区顺序、日志流生态", "日志、埋点、大数据流处理"],
        ["Redis Stream", "复用 Redis，轻量入门", "小规模异步/演示；可靠性弱于专业 MQ"],
    ],
    widths=[2.6, 8.2, 6.0],
)
add_para(doc, "关键概念：生产者（Producer）、交换机 Exchange、队列 Queue、消费者 Consumer、ACK 确认、死信队列 DLQ、消息幂等。面试常问“MQ 如何保证不丢消息”？答案要分层：生产者确认（publisher confirm）、Broker 持久化、消费者 ACK、消费失败重试与死信兜底。")
add_callout(doc, "最实用的可靠模式：Outbox",
            "直接在业务代码里“先写数据库，再发 MQ”有风险：事务提交后进程崩溃，消息就丢了；事务里发 MQ，MQ 成功而数据库回滚，又会出现假消息。正确做法是：业务事务内写业务表 + outbox_event；一个后台中继（relay）轮询 outbox 并发送到 MQ；发送成功后标记已发送；消费者按唯一业务键幂等处理。本项目已经存在 outbox_event 表但尚未启用，正好可以升级。")

add_h2(doc, "1.7 分布式事务与最终一致性：要不要上 Seata？")
add_para(doc, "单体里一个 `@Transactional` 能保证多张表要么全成功要么全失败。拆成服务后，订单在 trade、任务在 fulfillment、客服工单在 support，如果一次操作要改多个服务，就不能再用本地事务覆盖全部。")
add_bullets(doc, [
    ("2PC/XA：", "强一致、两阶段提交，性能与可用性差，现代互联网系统少用。"),
    ("TCC：Try 预留 → Confirm 确认 → Cancel 取消，适合资金/库存；但业务代码要写三套逻辑。"),
    ("Saga：把一个长流程拆成多个本地事务，每一步都有补偿动作；适合订单履约链路。"),
    ("本地事务 + Outbox + MQ + 幂等：", "最常用、成本最低的最终一致方案。先保证业务本地事务，再通过消息让下游最终一致。"),
    ("Seata：", "阿里开源分布式事务框架，支持 AT/TCC/SAGA 等模式，学习/面试常见；但引入后对表结构、代理、运维都有要求，不适合在小型项目里到处使用。"),
])
add_para(doc, "**对真香外卖的结论**：不要把订单、券、退款拆到多个服务后依赖 Seata 维持强一致；更好的方案是保留交易域同库同事务，对跨域动作（通知骑手、报表、客服、AI 索引）使用 Outbox + MQ + 幂等。只有在专门做“分布式事务实验/面试演示”时，才考虑单独搭一个 Seata 小实验，不要污染主链路。")

add_h2(doc, "1.8 微服务中的认证、权限与数据范围")
add_para(doc, "微服务后认证问题会变复杂：用户只登录一次，服务 A 怎么知道是谁、属于哪个商户/门店？常见做法是：登录由 auth 服务签发 JWT，网关统一验签并把身份信息（userId、role、merchantId、storeId/tokenVersion）传给下游；下游服务仍需做自己的权限与数据范围校验，不能盲信外部请求头。")
add_bullets(doc, [
    ("JWT/JWS：", "无状态令牌，包含身份声明；需要短期有效、密钥轮换、刷新与失效机制。"),
    ("内部调用身份：", "网关转发时附带短时签名头，或使用服务间 mTLS（服务网格自动管理）；严禁前端传什么 `X-Store-Id` 就信什么。"),
    ("RBAC + DataScope：", "项目里已有的 `DataScopeService` 逻辑要保留到每个业务服务中；AI 工具调用交易内部接口时必须携带当前数据范围，交易服务再次校验。"),
    ("秘密管理：", "数据库密码、JWT secret、DeepSeek Key、MQ 密码放环境变量/密钥管理服务，不进 Git、不进 Nacos 明文。"),
    ("审计与脱敏：", "写操作、越权拒绝、转人工、审批等写 `audit_log`；日志中对手机号、地址、密钥脱敏。"),
])
add_para(doc, "工具层面：Spring Security 可做统一认证/方法权限；JJWT 已在本项目使用；大规模可上 OAuth2/OIDC、Keycloak/Authing；企业内部可配合 Vault/KMS。对当前项目，先做“网关统一验签 + 内部签名透传 + 每服务 DataScope 复核”即可，不必引入整套 OAuth2 授权服务器。")

add_h2(doc, "1.9 分布式锁、幂等与定时任务")
add_para(doc, "多实例后，同一个定时任务可能被两个实例同时执行；两个并发请求可能同时处理同一个退款/抢单；重复消息可能被消费两次。常用工具与原则：")
add_table(
    doc,
    ["问题", "首选方案", "备选/工具"],
    [
        ["并发抢单/扣资源", "数据库 CAS 条件更新 + 唯一约束（项目已在用）", "Redis Lua 原子脚本、Redisson 分布式锁"],
        ["接口重复提交", "业务幂等键 + 幂等表 + 请求去重", "Idempotency-Key、Redis SETNX（配合过期）"],
        ["定时任务重复执行", "ShedLock 防止多实例同时跑（依赖数据库/Redis）", "XXL-Job 分布式调度、单实例调度+主从"],
        ["长延迟通知/超时关闭", "RabbitMQ 延迟队列/死信 + 到期消费", "@Scheduled 轮询 + 状态表（规模小可用）"],
        ["分布式锁", "Redisson（可续期、可重入）", "ZooKeeper/etcd、数据库行锁（小规模）"],
    ],
    widths=[3.2, 7.4, 6.2],
)
add_para(doc, "原则是先数据库（唯一索引、CAS、状态机），再 Redis（原子脚本/锁），最后才用复杂协调服务。锁定范围要小、超时要设置，且所有锁和定时任务都应该配合幂等。")

add_h2(doc, "1.10 可观测性：指标、日志、链路与告警")
add_para(doc, "微服务出了故障，常见症状是“用户说点了没反应”，但不知道是网关、注册中心、trade、AI、MQ 还是数据库。可观测性就是让系统“自己说话”。")
add_bullets(doc, [
    ("指标 Metrics：", "计数器/仪表盘（QPS、延迟 P50/P95/P99、错误率、线程池、连接池、MQ 堆积、AI 调用耗时/失败/Judge 回退率）。"),
    ("日志 Logs：", "结构化 JSON 日志，统一字段（traceId、service、userId 脱敏、storeId、method、latency、result）；集中检索（Loki/ELK）。"),
    ("链路 Tracing：", "一个请求跨多个服务时，全链路有同一个 traceId，能画出调用树和每段耗时；SkyWalking、Jaeger、Zipkin、OpenTelemetry。"),
    ("告警 Alerting：", "错误率升高、延迟升高、MQ 堆积、下架/库存异常、AI 服务不可用等主动通知。"),
])
add_table(
    doc,
    ["层", "工具", "本项目怎么用"],
    [
        ["基础监控", "Spring Boot Actuator + Micrometer + Prometheus", "每个服务暴露 /actuator/prometheus，Prometheus 采集，Grafana 出图"],
        ["链路追踪", "Micrometer Tracing / OpenTelemetry，或 SkyWalking Agent", "网关生成/透传 traceId，跨 Feign/MQ 传播"],
        ["日志", "Logback 结构化 JSON + Loki/ELK", "统一日志格式，按 traceId 串联；生产只留必要字段并脱敏"],
        ["告警", "Alertmanager / Grafana Alerting", "接口 5xx、P99、MQ 堆积、AI 降级率、定时任务失败"],
        ["AI 专用", "现有 ai_run/ai_tool_call/ai_eval_run + 扩展 metrics", "模型延迟/成本、工具成功率、Judge 回退比例、检索命中率"],
    ],
    widths=[3.0, 6.8, 7.0],
)

add_h2(doc, "1.11 容器、编排与 CI/CD")
add_para(doc, "Docker 把服务连同运行环境打包成镜像；Docker Compose 用一份 YAML 编排多容器（应用、Nginx、Redis、Qdrant、MQ、Nacos）；Kubernetes 负责大规模自动扩缩容、滚动更新、自愈和网络策略。对个人项目与中小团队：Compose 够用，先把 Dockerfile、健康检查、配置注入、数据卷、备份做好，比急着上 K8s 更有价值。")
add_para(doc, "CI/CD 负责“代码提交后自动构建、测试、打包镜像、部署”。常用：GitHub Actions、Jenkins、GitLab CI、Harbor（私有镜像仓库）、SonarQube（代码质量）。项目已有 `.github/workflows/ci.yml` 的雏形，但需确保 token 有 workflow 权限并真正推到仓库。")

add_h2(doc, "1.12 API 契约与测试工具")
add_para(doc, "拆服务后，接口契约是团队之间的“合同”。建议使用 OpenAPI/Swagger/Knife4j 生成接口文档；消费者驱动契约测试（Spring Cloud Contract）可防止服务提供方随意改字段；测试层次：单元测试（JUnit5 + Mockito）→ 集成测试（Testcontainers + Flyway）→ 契约测试 → 端到端（Playwright/Cypress）→ 性能测试（k6/JMeter）。本项目已有自定义 Python + CDP 验证脚本，可把它们升级成 Playwright 测试套件。")

add_h2(doc, "1.13 服务网格（Service Mesh）")
add_para(doc, "服务网格（Istio、Linkerd、Envoy）把流量治理从业务代码里下沉到基础设施：自动 mTLS、重试、灰度、流量镜像、遥测。它适合服务非常多、多团队、多语言的大规模场景；代价是复杂度和资源消耗。对真香外卖这种项目，**现在不需要**；知道它是什么、什么时候用即可。")

add_h2(doc, "1.14 常用工具总表（速查）")
add_table(
    doc,
    ["层/能力", "常见工具", "一句话作用", "本项目建议"],
    [
        ["API 网关", "Spring Cloud Gateway、Nginx、Kong、APISIX", "统一入口、路由、鉴权前置、限流", "Nginx 留静态+入口；Gateway 做 API 路由"],
        ["注册/配置", "Nacos、Eureka、Consul、Apollo", "服务发现、集中配置", "Nacos（注册+配置）"],
        ["服务调用", "OpenFeign、RestClient、Dubbo、gRPC", "服务间远程调用", "OpenFeign + LoadBalancer"],
        ["熔断限流", "Resilience4j、Sentinel、Hystrix(老)", "超时、重试、熔断、限流、降级", "Resilience4j 为主，Sentinel 可选学习"],
        ["消息队列", "RabbitMQ、RocketMQ、Kafka、Redis Stream", "异步解耦、可靠投递、补偿", "RabbitMQ + Outbox"],
        ["分布式事务", "Seata、Saga、TCC、本地事务+Outbox", "跨服务数据一致性", "不引入 Seata；Outbox+MQ+幂等"],
        ["分布式锁/调度", "Redisson、ShedLock、XXL-Job、Redis Lua", "并发控制、任务防重", "DB CAS + 唯一索引优先；ShedLock 定时任务"],
        ["监控指标", "Actuator、Micrometer、Prometheus、Grafana", "暴露/采集/展示指标、告警", "全服务接入，Grafana 看板"],
        ["链路日志", "SkyWalking、OpenTelemetry、Jaeger、Loki、ELK", "traceId、调用链、日志检索", "先统一 traceId + 结构化日志，再上 SkyWalking/OTel"],
        ["容器部署", "Docker、Compose、K8s、Harbor", "打包、编排、发布", "Compose（演示）→ K8s（可选）"],
        ["CI/质量", "GitHub Actions、Jenkins、SonarQube", "自动构建测试/质量扫描", "GitHub Actions 补齐单测/构建/镜像"],
        ["测试", "JUnit5、Mockito、Testcontainers、Playwright、k6", "单测、集成、端到端、压测", "优先补业务状态机与 E2E 冒烟"],
        ["API 文档", "Knife4j、Swagger/OpenAPI、Spring Cloud Contract", "接口文档、契约测试", "Knife4j 文档 + 核心接口契约"],
        ["服务网格", "Istio、Linkerd、Envoy", "基础设施层流量治理/mTLS", "暂不引入"],
    ],
    widths=[2.6, 5.3, 4.9, 4.0],
)

# ---------------- 第 2 章 ----------------
add_h1(doc, "第 2 章 真香外卖项目现状分析")
add_h2(doc, "2.1 当前架构一图看懂")
add_image(doc, ASSET_DIR / "current_arch.png", width_cm=16.3, caption="图 2-1  真香外卖当前单体架构（2026-12-28，Flyway V56）")
add_para(doc, "当前系统是“一个 Spring Boot 进程 + 四端 + 多个外部依赖”的典型单体架构。所有业务（用户、商家、平台、骑手、AI、客服、报表、定时任务）都在一个 `sky-take-out` 后端里，共用一套 MySQL、Redis 和 Qdrant。")
add_para(doc, "优点：部署简单（一个 jar）、跨模块事务可以直接用 `@Transactional`、跨表查询方便（报表/参谋/AI 工具）、联调成本低。缺点：任意模块故障都可能影响全局；不能单独扩 AI 服务；代码边界靠自觉；发布需要整体回归。")

add_h2(doc, "2.2 当前技术栈清单")
add_table(
    doc,
    ["层次", "当前选型", "备注/现状"],
    [
        ["后端语言", "Java 17", "LTS；可升级到 Java 21 LTS（需验证依赖兼容）"],
        ["框架", "Spring Boot 3.5.15、Spring AI 1.1.8、MyBatis、Druid、PageHelper", "单体服务，Maven 多模块（sky-common/sky-pojo/sky-server）"],
        ["接口文档", "Knife4j 4.5.0", "管理端/用户端接口文档"],
        ["认证鉴权", "JJWT 0.12.6 + 3 套 JWT（用户/员工/骑手）+ RBAC + DataScopeService", "已有门店/商户数据范围治理（MERCHANT_OWNER 等）"],
        ["数据库", "MySQL 8（192.168.40.133:3306，外置 VM）", "Flyway 迁移到 V56；是当前单点风险之一"],
        ["缓存", "Redis 7（Docker 容器）", "营业状态、缓存、GEO、部分会话辅助"],
        ["向量检索", "Qdrant + Ollama mxbai-embed-large（1024 维）+ 内存 BM25 + RRF", "知识库文档 13 篇 / 89 块（V56）"],
        ["大模型", "DeepSeek deepseek-chat（外部 API）", "生成、Judge、参谋建议；需密钥限流/脱敏"],
        ["实时通信", "SSE（AI 流式输出）+ WebSocket（人工客服）", "WebSocket 会话目前在单机内存表"],
        ["文件与报告", "本地 upload；POI/PDFBox 等", "知识库文件上传、导出等"],
        ["定时任务", "@Scheduled（退款超时、客服超时、群接龙等）", "多实例部署时会重复执行"],
        ["前端-用户", "uni-app H5（web-user）", "静态构建到 html/user；PC 外壳 pc.html"],
        ["前端-商家", "Vue 2.6.14 + Element UI 2.15 + Vuex3 + vue-router3 + TypeScript4.9.5 + webpack5", "merchant-admin-rebuilt；部分页面来自 source map 恢复"],
        ["前端-平台", "原生 HTML/JS SPA（platform-admin）", "无构建框架/类型检查；单文件 app.js"],
        ["前端-骑手", "uni-app H5（rider-app）", "与用户端同款视觉"],
        ["小程序", "mp-weixin", "未纳入当前主验证链路"],
        ["部署", "Docker Compose（app/nginx/redis/qdrant）；Nginx 1.20.2", "MySQL 外置；app 镜像需按新代码重建"],
        ["CI/CD", "GitHub Actions 工作流（本地）", "因 token `workflow` scope 未推送到 GitHub"],
        ["可观测性", "Actuator（health/info/metrics）+ AI run/eval 日志", "无 Prometheus/Grafana/链路追踪"],
    ],
    widths=[2.7, 7.4, 6.7],
)

add_h2(doc, "2.3 已经具备的“微服务友好基础”")
add_para(doc, "项目虽然还是单体，但前期已经做了不少对将来拆分非常有利的设计：")
add_bullets(doc, [
    ("权限与数据范围分层：", "DataScopeService 统一计算平台/商户/门店数据范围；各 Mapper 已支持 `storeIds` 列表；MERCHANT_OWNER 隔离已专项验证。"),
    ("三套 JWT 与独立拦截器：", "用户、员工、骑手三套 token，天然接近 auth 服务的职责边界。"),
    ("AI 模块按业务分包：", "`com.sky.ai`、`com.sky.agent` 相对独立，AI 对话、RAG、参谋、审批、评测自成体系，是最适合先拆的服务候选。"),
    ("数据库演进规范：", "Flyway V1–V56 全量迁移；后续每个服务可独立管理自己的 schema 与迁移。"),
    ("评测与基线：", "225 题分层评测（regression 200/acceptance 24/online 1）、最近验收 24/24、回归 200/200（2026-12-28）；拆 AI 后可用同一套评测衡量有无退化。"),
    ("AI 工具调用与降级：", "已有规则路由 → 受控工具 → 混合 RAG → 引用校验 → 多 Agent → Judge fail-closed → 规则兜底的链路，拆分后容易增加超时/熔断/降级。"),
    ("客服与事件化基础：", "V51–V54 工单/坐席/WebSocket/超时任务；`outbox_event` 表已经存在，是 Outbox 模式的现成切入点。"),
    ("容器化与健康检查：", "Compose 四容器、Actuator health、Dockerfile 已有，具备扩展 Nacos/MQ/Gateway 容器的经验。"),
])
add_callout(doc, "一句话总结",
            "这个项目已经有“业务边界意识”和“数据隔离/评测/可观测雏形”，不是从零开始拆；缺的主要是进程边界、治理层、消息异步和多实例能力。")

add_h2(doc, "2.4 直接一次性拆微服务的痛点")
add_para(doc, "如果把当前单体今天直接按表/按模块拆成 10 个服务，会立刻遇到下面这些问题：")
add_table(
    doc,
    ["当前强耦合点", "涉及的模块/表", "如果直接拆会怎样"],
    [
        ["下单/支付/取消事务", "购物车、优惠券、订单、订单明细、库存/状态、幂等记录", "一个事务跨 3–5 个服务，需要分布式事务/补偿；否则出现“有订单无券/有订单无明细”"],
        ["退款与骑手补偿", "退款申请、订单状态、骑手任务、收入流水", "取餐前 10 分钟自动退款、取消补偿 50% 配送费等需要跨服务事件一致性"],
        ["商家接单→呼叫骑手→骑手送达", "订单状态机、delivery_task、任务事件、WebSocket 通知", "订单服务与履约服务状态需双向同步，容易出现“订单已完成但骑手任务未关闭”等不同步"],
        ["报表/参谋/AI 工具跨域查询", "orders、order_detail、dish、review、coupon 等", "原来 SQL/JOIN 一次查完；拆后要 N 次 HTTP 或维护读模型，延迟与失败点增多"],
        ["人工客服超时与 WebSocket", "handoff_ticket、handoff_agent、内存会话表、@Scheduled", "多实例下内存会话互相看不到，定时任务会重复执行"],
        ["登录与数据范围", "JWT claims、BaseContext、DataScopeService", "远程调用后 ThreadLocal 丢失，必须跨网关/Feign 显式传递并二次校验"],
        ["前端和 Nginx 路由", "四端页面、/api/**、/ws/**、/upload/**", "如果路由规则变化，需要同步改前端和 Nginx，否则 404/登录失效"],
    ],
    widths=[3.5, 6.0, 7.3],
)
add_para(doc, "因此必须采用“渐进式拆分”。下一章给出推荐的目标架构与边界。")

# ---------------- 第 3 章 ----------------
add_h1(doc, "第 3 章 面向真香外卖的目标架构与边界设计")
add_h2(doc, "3.1 五条设计原则")
add_bullets(doc, [
    ("业务边界优先：", "按“交易、履约、AI、客服、认证”等业务域划分；每个服务用一句话能解释清楚职责。"),
    ("交易强一致域不拆散：", "订单、购物车、优惠券、退款等必须在同一个服务/数据库中本地事务完成；拆分只发生在非核心/可最终一致的域。"),
    ("先治理后拆分：", "先把 Gateway、Nacos、监控、测试基线搭起来，再拆服务；避免拆完才发现排查不了。"),
    ("异步优先，同步克制：", "非实时依赖尽量走事件；必须同步读取的场景才用 Feign，并配置超时/降级/缓存。"),
    ("可回退、可度量：", "每一阶段都保留旧路由/feature flag 与回滚方案；用现有 225 题评测、接口测试、页面检查做验收。"),
])

add_h2(doc, "3.2 目标架构图")
add_image(doc, ASSET_DIR / "target_arch.png", width_cm=16.8, caption="图 3-1  目标微服务架构（推荐渐进式方案）")
add_para(doc, "目标架构并不是一次性变成最终形态。图中“fulfillment-service”可先留在 trade-service 内，等 Phase 5 再拆；report-service 可作为可选读模型，初期保留在 trade 或 AI 参谋内部。")

add_h2(doc, "3.3 服务边界建议")
add_table(
    doc,
    ["服务", "负责什么", "拥有的数据/资源", "何时拆"],
    [
        ["gateway-service", "统一 API 入口：按路径路由、JWT 前置验签、限流、跨域、WS/SSE 代理、日志采集",
         "无业务数据库（统计/路由配置可入 Nacos）", "Phase 2 必做"],
        ["auth-service", "用户/商家员工/骑手/平台登录，JWT 签发与刷新，令牌失效，权限/角色定义（可先保留在 monolith，后续独立）",
         "user、employee、rider、sys_role、sys_permission、sys_role_permission、tokenVersion 等", "Phase 2~3（先网关+Nacos，后独立认证）"],
        ["trade-service（核心交易域）", "商户、门店、分类、菜品、套餐、购物车、订单、支付（模拟）、退款、优惠券、团购核销、报表基础统计、商品数据范围",
         "merchant、store、category、dish、setmeal、shopping_cart、orders、order_detail、coupon、agent_refund_request、report 查询所需表", "保留单体核心，不改本地事务"],
        ["fulfillment-service", "骑手账号、上线状态、抢单大厅、任务状态机（WAIT_CALL→PENDING→…）、送达、收入流水、补偿、异常上报、骑手位置",
         "rider*、delivery_task、delivery_task_event、delivery_exception、rider_income_ledger、rider_location", "Phase 5 可选（先事件化）"],
        ["ai-service", "AI 点餐管家（路由/工具/流式输出）、RAG 检索与引用校验、知识库文档、商家 AI 参谋、对话/审批/评测、AI run 观测",
         "ai_* 业务表、ai_conversation、ai_message、ai_run、ai_tool_call、ai_eval_*、knowledge_doc/chunk、Qdrant collection + 索引缓存", "Phase 3 第一个拆出的业务服务"],
        ["support-service", "人工客服工单、客服坐席上线/心跳、自动分配/接单、消息、转接、超时提醒/自动关闭、评价、质检统计、WebSocket 会话",
         "handoff_agent、handoff_agent_scope、handoff_ticket、ai_message（客服相关消息可独立表/共享只读映射）", "Phase 4 拆出"],
        ["report-service（可选）", "经营工作台、平台/商户统计、评价汇总等读模型",
         "只读视图/汇总表（由事件更新）", "后续按规模；初期保留 trade 内或合并到 AI 参谋"],
        ["notification-service（可选）", "短信/站内提醒/WS 推送等统一出口",
         "通知记录、模板", "Phase 5+；初期由 MQ 消费者或 support 承担"],
    ],
    widths=[2.7, 5.7, 5.7, 2.7],
)

add_h2(doc, "3.4 数据归属与拆分原则")
add_para(doc, "**第一条：同库先分 schema，禁止跨 schema JOIN。** 不需要一开始就准备 5 台数据库；可以先在同一个 MySQL 实例里为每个服务建独立 schema/database，各自用独立数据库账号与 Flyway 历史表；跨域数据通过 API/事件获得。")
add_table(
    doc,
    ["原则", "说明", "反例（不要做）"],
    [
        ["每表只有一个主人", "一张表由一个服务读写；其他服务只能读 API/事件副本", "AI 服务直接 SELECT orders 表"],
        ["跨服务只传 DTO/事件", "服务间用带版本号的 DTO 或事件，不暴露 JPA/MyBatis Entity", "Feign 直接返回数据库 Entity + 反向依赖"],
        ["共享数据通过读模型", "报表/参谋需要订单与评价时，由事件或内部 API 组装快照", "报表服务跨库 JOIN 订单和评价"],
        ["外键不跨服务", "服务内部可保留外键；跨服务用业务 ID + 校验", "退款表直接外键到另一个服务的订单表"],
        ["每个服务独立迁移", "Flyway per service，按服务演进表结构", "一个中央 SQL 目录同时改所有服务的表"],
    ],
    widths=[3.2, 7.6, 6.0],
)
add_para(doc, "关于 AI 数据：`ai-service` 应拥有 `ai_*` 表、知识库表和 Qdrant；它需要菜单/订单/购物车等事实时，通过 **trade-service 内部 API**（带数据范围）获取，而不是直接跨表查。对历史数据可建 `ai_fact_snapshot` 等读模型缓存，减少实时调用。")
add_para(doc, "关于客服数据：`support-service` 应拥有工单、坐席、坐席分配范围和客服消息；AI 对话历史表如 `ai_message` 暂留 ai-service 也可以，但更清晰的是由 support 拥有“人工会话消息”、ai 拥有“AI 会话消息”，或由 support 统一消息表并提供查询接口。初期可采用过渡方案：先把客服相关表整体迁移到 support schema，AI 仅通过 API 查询会话模式。")

add_h2(doc, "3.5 服务间通信矩阵")
add_table(
    doc,
    ["调用方 → 被调方", "方式", "场景", "超时/失败策略"],
    [
        ["Gateway → 所有服务", "HTTP 路由", "所有外部请求、WS/SSE", "连接超时/响应超时；503 统一返回；Nginx fallback"],
        ["ai-service → trade-service", "Feign 同步 + 超时", "读菜单/套餐/购物车/订单/门店、提交订单（仅授权工具）", "单次 1–3s；超时降级文案；写操作需用户确认 + 幂等键"],
        ["trade-service → fulfillment-service", "事件为主 + 内部 API 查询", "接单/呼叫骑手/取消/退款事件同步任务；查询任务状态", "MQ 重试 + 死信；API 超时读缓存/提示稍后刷新"],
        ["trade-service → support-service", "事件/内部 API", "订单/退款状态供客服查询；转人工触发建单（由 AI/support 协调）", "异步通知不阻塞主交易；查询失败时可人工查看订单号"],
        ["ai-service → support-service", "Feign（转人工建单）", "用户要求转人工/边界兜底时创建工单", "超时则提示稍后重试/保留排队；幂等按会话+消息"],
        ["fulfillment-service → trade-service", "事件（送达/取消）更新订单状态或本地 API", "送达/取消/补偿后同步订单状态", "事件幂等 + 对账 job；未知状态可人工核验"],
        ["support-service → trade-service", "Feign 只读", "客服查订单/退款状态/金额", "短超时；失败显示重试按钮，不阻塞聊天"],
        ["gateway/auth → 各服务", "Gateway 验签 + 内部头/签名", "传递 userId/role/merchantId/storeId/tokenVersion", "缺失/非法则 401/403；下游再校验"],
    ],
    widths=[3.4, 3.1, 5.3, 5.0],
)

add_h2(doc, "3.6 关键业务链路在微服务下怎么保证一致")
add_h3(doc, "场景 A：用户下单 + 模拟支付")
add_numbered(doc, [
    "用户 H5 请求经 Gateway 到 trade-service（或用户服务路由到 trade 服务）提交订单；带 Idempotency-Key。",
    "trade-service 本地事务内完成校验、写 orders/order_detail、扣优惠券、清空购物车、写 idempotency_record、写 outbox_event（ORDER_SUBMITTED / ORDER_PAID）。",
    "事务提交后，Outbox Relay 把事件发到 RabbitMQ。",
    "fulfillment-service（若独立）消费 ORDER_ACCEPTED 后创建 WAIT_CALL 任务；report 读模型更新统计；notification 发提醒。",
    "每个消费者用 eventId + orderId 幂等表防重复；失败重试进入死信，告警并人工补偿。",
    "用户/商家/骑手订单页继续轮询/WS 更新；因为已经做了前端 4–5 秒轮询，可容忍秒级最终一致。",
])
add_callout(doc, "关键取舍",
            "下单、优惠券、购物车、订单必须留在同一个本地事务中。只有“不需要参与强一致”的衍生动作（建任务、通知、报表、AI 索引）才异步化。不要为了“看起来 microservices”把结算链路拆开。")

add_h3(doc, "场景 B：商家接单 → 呼叫骑手 → 骑手送达")
add_para(doc, "若 fulfillment 独立：trade-service 提供 `/api/admin/order/{id}/confirm`、`/callRider`，本地更新订单状态并写 outbox；fulfillment-service 消费事件后创建任务（WAIT_CALL）或把任务转为 PENDING；骑手 accept/arrive/pickup/deliver 在 fulfillment 更新任务并写 outbox；trade-service 消费事件更新订单状态（并校验版本/幂等）。任何一步失败由事件重试和定时对账补偿；用户页面轮询可以接受短时间延迟。若暂时不拆 fulfillment，则上述状态机继续在单体里本地事务完成，最稳。")
add_h3(doc, "场景 C：退款申请、自动通过、取消补偿")
add_para(doc, "退款申请与订单状态由 trade-service 拥有；取餐前 10 分钟自动通过可用 RabbitMQ 延迟消息（或定时扫描 + ShedLock）；通过后 trade 写 outbox REFUND_APPROVED/ORDER_CANCELLED；fulfillment 消费后取消任务、按规则写入 50% 补偿；骑手收入与订单状态最终一致。送达时对未处理退款的处理（失效）也由 trade 本地状态机完成并发布事件。")
add_h3(doc, "场景 D：AI 点餐管家与转人工")
add_para(doc, "ai-service 负责对话路由、RAG、工具与多 Agent；需要业务事实时通过 Feign 调 trade/fulfillment 的内部只读接口，携带当前 userId/storeId 的签名上下文。用户请求转人工或到达边界时，ai-service 调用 support-service 创建工单并切换会话模式；support 拥有工单/坐席/WebSocket 会话，多实例时使用 Redis Pub/Sub（或 RabbitMQ fanout）广播消息；AI 和用户端通过轮询/WS 获取状态。AI 与客服之间的消息也通过事件或接口同步，避免直接读对方表。")
add_h3(doc, "场景 E：数据范围与权限跨服务")
add_para(doc, "Gateway 校验 JWT 后生成内部签名头（例如 HMAC-SHA256 短期签名），包含 userId、role、merchantId、storeId、tokenVersion、traceId；下游服务验证签名并重建自己的上下文，再用现有 DataScopeService 规则（PLATFORM_ADMIN 全部、MERCHANT_OWNER 该商户门店集合、STORE_MANAGER/STAFF 单店）过滤数据。**绝对不能**让浏览器直接传 `X-Merchant-Id` 就被信任；内部调用的签名密钥只放在服务端/环境变量。")

add_h2(doc, "3.7 前端、Nginx 与接口路径的兼容策略")
add_para(doc, "为了降低拆分风险，建议保持现有前端路径和 API 前缀不变：")
add_code(doc, """
浏览器/小程序
  → Nginx :80（静态资源：html/sky, html/platform, html/user, html/rider）
  → /api/**、/ws/**、/upload/** 转发到 Gateway
  → Gateway 根据路径路由：
       /api/user/**          → trade-service / user APIs（AI 相关子路径 → ai-service）
       /api/admin/**         → trade-service / auth / support / ai 按子路径
       /api/rider/**         → fulfillment-service
       /ws/handoff/**        → support-service
       /api/actuator/health  → 各服务健康检查聚合
""")
add_para(doc, "Nginx 的 `location /api/`、`/api/user/`、`/api/rider/`、`/ws/` 以及静态目录 routing 继续保留，只是上游从单体 8080 改为 Gateway。前端代码无需大改；AI 的 SSE 流式接口要确保 Gateway/Nginx 关闭缓冲、延长超时（项目 Nginx 已为 SSE 配过）。")

# ---------------- 第 4 章 ----------------
add_h1(doc, "第 4 章 技术选型与分阶段实施计划")
add_h2(doc, "4.1 推荐主线技术栈（轻量稳妥版）")
add_table(
    doc,
    ["能力", "推荐选型", "为什么选它", "引入阶段"],
    [
        ["API 网关", "Spring Cloud Gateway", "Spring 生态、路由/过滤器/限流/WebSocket/SSE 支持齐全；与 Nginx 分工清晰", "Phase 2"],
        ["注册 + 配置", "Nacos", "注册发现与配置中心一体，中文资料多，运维成本低", "Phase 2"],
        ["服务调用", "OpenFeign + Spring Cloud LoadBalancer", "声明式接口、易读；HTTP/JSON 调试方便", "Phase 3"],
        ["容错", "Resilience4j（超时/重试/熔断/舱壁/限流）", "Boot 3 适配好、无额外控制台依赖，单测友好；Sentinel 可作进阶演示", "Phase 3"],
        ["消息队列", "RabbitMQ + Outbox", "业务量适中，Exchange/Queue/ACK/死信/延迟概念直观", "Phase 4"],
        ["异步可靠性", "outbox_event + 幂等消费表", "解决“业务提交了但消息丢了/重复消费”", "Phase 4"],
        ["分布式事务", "不使用 Seata；Saga/补偿 + Outbox", "减少复杂度，保持强事务在 trade 内", "全程"],
        ["定时任务防重", "ShedLock（或单调度实例）", "多实例防重复执行；先不引入 XXL-Job", "Phase 4"],
        ["WebSocket 多实例", "Redis Pub/Sub + 连接归属实例", "把各实例会话通过频道广播；可与现有轮询降级共存", "Phase 4"],
        ["指标监控", "Actuator + Micrometer + Prometheus + Grafana", "标准组合，几行依赖即可暴露指标", "Phase 2 起"],
        ["链路/日志", "Micrometer Tracing/OTel 或 SkyWalking Agent；Logback JSON", "traceId 贯穿 Gateway→服务→MQ；逐步替代人工查日志", "Phase 4~5"],
        ["容器与 CI", "Docker Compose（先）→ GitHub Actions/GHCR → K8s（可选）", "演示/学习友好；先把镜像构建与流水线自动化", "Phase 2/5"],
        ["测试", "JUnit5 + Mockito + Testcontainers + Playwright + k6", "覆盖状态机、集成、UI 回归与性能基线", "Phase 0 起逐步补"],
        ["安全", "Gateway JWT 校验 + 内部签名 + DataScopeService 复核；BCrypt/Argon2；HTTPS；限流", "跨服务权限不失效，防越权和密钥泄露", "Phase 2~3"],
        ["API 文档/契约", "Knife4j/OpenAPI + （可选）Spring Cloud Contract", "服务间接口有据可查，改字段有测试兜底", "Phase 3"],
    ],
    widths=[2.8, 5.8, 5.6, 2.8],
)

add_h2(doc, "4.2 备选路线：Spring Cloud Alibaba 全家桶（适合面试/课程对照）")
add_para(doc, "国内很多教程/面试会期待 Spring Cloud Alibaba 组合：Nacos（注册+配置）、Spring Cloud Gateway、OpenFeign、Sentinel（限流熔断）、Seata（分布式事务）、RocketMQ（消息）。优点是概念全、资料多、简历关键词齐全；缺点是组件多、版本对齐难、初步学习成本高，小项目容易“中间件一堆但业务没跑好”。")
add_table(
    doc,
    ["维度", "轻量稳妥主线（推荐）", "Spring Cloud Alibaba 全家桶"],
    [
        ["注册配置", "Nacos", "Nacos"],
        ["网关", "Spring Cloud Gateway", "Spring Cloud Gateway"],
        ["调用", "OpenFeign + LoadBalancer", "OpenFeign / Dubbo（可选）"],
        ["容错", "Resilience4j", "Sentinel（控制台/规则更丰富）"],
        ["消息", "RabbitMQ", "RocketMQ"],
        ["分布式事务", "Outbox + Saga，不用 Seata", "Seata（AT/TCC/SAGA）"],
        ["学习/面试", "原理清楚、易落地，面试可讲取舍", "关键词全，但要掌握版本兼容与各组件坑"],
        ["对真香外卖建议", "先走这条线", "了解概念、可做小实验，不必全栈引入"],
    ],
    widths=[2.7, 7.1, 7.2],
)

add_h2(doc, "4.3 路线图与阶段说明")
add_image(doc, ASSET_DIR / "roadmap.png", width_cm=16.6, caption="图 4-1  实施路线：先稳后拆，按阶段验收")
add_table(
    doc,
    ["阶段", "目标", "主要工作", "验收标准", "预计工作量"],
    [
        ["阶段 0：基线与边界", "有可回滚的起点，形成模块边界与测试基线",
         "打 tag/建分支；梳理业务域与表归属；现有 225 题评测与关键接口脚本固化；Docker Compose/数据库升级到 V56 并重建镜像；备份数据库；升级 GitHub Actions 权限并让 CI 跑起来",
         "当前功能/评测基线可复现；数据库备份可恢复；CI 能跑 Maven 测试；无业务行为变化", "1–2 天"],
        ["阶段 1：模块化单体", "先把单体内部拆出清晰模块，不改变部署",
         "包结构按业务域调整（trade/catalog/auth/ai/fulfillment/support）；抽取 Facade 接口；禁止跨模块直接调 Mapper；ArchUnit 测试边界；DataScope 视为公共能力",
         "原有接口/页面/评测不回归；领域依赖无环；关键模块有单元测试；团队/自己能说清每个模块职责", "3–5 天"],
        ["阶段 2：Gateway + Nacos 治理层", "服务暂时还是一个后端，但具备微服务治理骨架",
         "搭建 Gateway 服务（独立模块，不混 MVC）；部署 Nacos（Compose 新容器）；单体注册为 `monolith-service`；Nginx `/api` 与 `/ws` 指向 Gateway；路由保持原路径规则；统一鉴权前置；健康检查",
         "全部四端页面与 API 通过 Gateway 正常访问；Nacos 能看到实例；停掉 Gateway 时错误可控；旧直连可回退；监控基础指标可见", "3–5 天"],
        ["阶段 3：AI 服务独立", "首个真正独立的业务服务，复用现有 AI 资产",
         "新建 ai-service Spring Boot 工程；迁移 `com.sky.ai`/`com.sky.agent` 及相关控制器、定时任务、`ai_*` 表与 Qdrant 访问；trade 提供内部只读/受限写接口（带签名数据范围）；Feign 超时/重试/降级；Gateway 路由 `/api/user/ai/**`、`/api/admin/ai/**`、`/api/admin/copilot/**`、`/api/admin/rag/**` 等；补 container 与 health",
         "AI 225 题评测基线不回退；订单等主流程不受 AI 服务宕机影响（降级提示）；跨服务数据范围校验通过；延迟在可接受范围（对比单体内）；有回滚到单体的开关", "1–2 周"],
        ["阶段 4：Support + RabbitMQ + 多实例", "客服独立、异步可靠、支持横向扩展",
         "拆 support-service（工单/坐席/消息/WS/评价/统计）；Redis Pub/Sub 广播 WS 会话；Outbox + RabbitMQ 处理通知/延迟任务/跨服务事件；ShedLock 防定时任务重复；幂等消费表；MQ DLQ 告警",
         "双实例 support 下，用户与客服在不同实例可实时互通；停一实例自动重连/轮询兜底；重复消息不重复处理；定时任务不双跑；订单/退款/券主链不受影响", "1–2 周"],
        ["阶段 5：可观测与可选拆分", "达到可演示/可运维的完整形态",
         "Prometheus/Grafana、SkyWalking/OTel、结构化日志、告警；Docker 镜像 CI 推送 GHCR/私有 registry；压测（k6）与瓶颈分析；可选拆 fulfillment-service（事件化订单/任务同步）或建 report 读模型",
         "关键指标有大盘和告警；一条下单/转人工链路的 trace 完整可视；部署可回滚；拆分后原评测/接口验收仍通过（若有独立验收）", "1–2 周"],
    ],
    widths=[2.6, 3.5, 5.6, 3.7, 1.5],
)
add_callout(doc, "给个人项目的现实建议",
            "如果时间有限（例如面试前 2–4 周），建议完成阶段 0–3，并补一部分阶段 4 的 Outbox/可观测性即可。不要为了“微服务”牺牲项目稳定性和业务完整度；面试官更看重你能否讲清楚拆分边界、为什么这样拆、如何验证与回滚。", tone="yellow")

add_h2(doc, "4.4 关键接口与配置示意")
add_h3(doc, "（1）内部接口与数据范围上下文")
add_para(doc, "Gateway 对 JWT 验证通过后，生成内部调用签名（HMAC），把用户/角色/商户/门店/tokenVersion 放进内部请求头。Feign 拦截器负责向后转发并在下游校验。")
add_code(doc, """
// Feign 请求拦截器：从当前线程上下文取数据范围，附加内部签名
public class InternalAuthRequestInterceptor implements RequestInterceptor {
    @Override
    public void apply(RequestTemplate template) {
        template.header("X-Internal-Service", "trade-service");
        template.header("X-User-Id", String.valueOf(BaseContext.getCurrentId()));
        template.header("X-Role", BaseContext.getRole());
        template.header("X-Data-Scope", String.join(",", ScopeContext.storeIds()));
        template.header("X-Timestamp", String.valueOf(System.currentTimeMillis()));
        template.header("X-Signature", InternalSigner.sign(template));
        template.header("X-Trace-Id", TraceContext.traceId());
    }
}
""", font_size=8.2)
add_h3(doc, "（2）Outbox 表与事件示例")
add_code(doc, """
-- 每个服务自己的 schema 里建
CREATE TABLE outbox_event (
  id              BIGINT PRIMARY KEY AUTO_INCREMENT,
  event_id        VARCHAR(64) NOT NULL,
  event_type      VARCHAR(64) NOT NULL,
  aggregate_type  VARCHAR(32) NOT NULL,
  aggregate_id    VARCHAR(64) NOT NULL,
  payload         TEXT NOT NULL,
  status          VARCHAR(16) NOT NULL DEFAULT 'NEW',  -- NEW/SENT/FAILED
  retry_count     INT NOT NULL DEFAULT 0,
  created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  published_at    DATETIME NULL,
  UNIQUE KEY uk_event_id (event_id),
  KEY idx_outbox_status (status, created_at)
);

-- 事件示例：订单支付成功（由 trade-service 本地事务写入）
{
  "eventId": "evt-20261228-0001",
  "eventType": "ORDER_PAID",
  "aggregateType": "ORDER",
  "aggregateId": "1797413170611",
  "payload": {"orderId": 1797413170611, "storeId": 1, "merchantId": 1, "paidAmount": 95.00}
}
""", font_size=8.2)
add_h3(doc, "（3）MQ 队列建议")
add_table(
    doc,
    ["Exchange / Queue", "生产者 → 消费者", "用途", "可靠性"],
    [
        ["trade.event.fanout / trade.event.queue", "trade → fulfillment / support / report", "订单支付/接单/取消/退款等业务事件", "持久化 + 手动 ACK + DLQ + Outbox 重试"],
        ["handoff.delayed.queue", "trade/support → support 超时任务", "客服/用户超时提醒、自动关闭", "延迟队列 + 幂等"],
        ["refund.delayed.queue", "trade → trade（可选）", "取餐前 10 分钟自动退款到期检查", "消息到期触发，再按状态机条件更新（CAS）"],
        ["ai.eval.async.queue（可选）", "ai → ai 评测 worker", "长评测任务异步化、避免接口超时", "任务表 + 幂等"],
        ["notification.exchange / sms.queue", "各服务 → notification", "短信/站内提醒/通知", "幂等 + 重试 + 失败告警"],
    ],
    widths=[4.0, 4.6, 4.2, 4.0],
)

add_h2(doc, "4.5 版本与依赖注意事项")
add_para(doc, "1）Spring Boot 3.x 与 Spring Cloud 必须使用官方兼容版本（Spring Cloud BOM 对齐），不要照抄 Boot 2.x 老教程的版本号；Nacos 客户端、Spring Cloud Alibaba 版本也需查兼容表。")
add_para(doc, "2）Gateway 基于 WebFlux，应做成独立 Maven 模块/独立服务，不要和业务 Web MVC 混在一个启动类里；业务服务继续用 Spring MVC 不要引入冲突依赖。")
add_para(doc, "3）OpenFeign 在 Boot 3 需要对应版本 + spring-cloud-starter-loadbalancer；如果只用 RestClient 也可以，Feign 不是强制。")
add_para(doc, "4）Spring AI 与 Spring Boot 3.5 已有版本约束，拆 AI 服务时与原版本一致最稳；Qdrant 客户端与 Ollama embedding 维度也要保持一致（本项目的 1024 维由 mxbai-embed-large 产生，换模型必须重建向量）。")
add_para(doc, "5）数据库迁移继续用 Flyway：拆分时每个服务独立 Flyway 历史表，先按 schema 划分；给服务独立数据库账号，权限只给本 schema。")

add_h2(doc, "4.6 与当前项目的具体映射（代码/表/路径）")
add_table(
    doc,
    ["模块/能力", "当前主要代码位置", "拆分后归属"],
    [
        ["AI 管家/RAG/Agent/参谋/评测", "sky-server com.sky.ai.*、com.sky.agent.*；AiController、AiOpsController、AdminRagController、MerchantCopilot*、AgentApprovalAdminController；ai_* 表、Qdrant、Ollama", "ai-service（Phase 3）"],
        ["人工客服", "HandoffService、HandoffAdminController、HandoffWebSocketHub、/ws/handoff/*、handoff_* 表、ai_message 会话", "support-service（Phase 4）"],
        ["订单/购物车/优惠券/退款", "OrderService/OrderServiceImpl、UserRefundService、AdminCouponService、Category/Dish/Setmeal、Report*、WorkSpace*", "trade-service（核心保留）"],
        ["骑手/派单/收入", "RiderTaskService、Rider*、delivery_*、rider_income_*、rider_location（V47/V48）", "fulfillment-service（Phase 5 可选）"],
        ["登录/权限", "JwtTokenAdminInterceptor/UserInterceptor/RiderInterceptor、EmployeeController、sys_role/sys_permission、DataScopeService", "auth-service 或先留 trade 作为 monolith，网关+Nacos 先上"],
        ["前端静态与入口", "fly_takeout/nginx-1.20.2/html/{sky,platform,user,rider}；Nginx 配置；web-user/rider-app/merchant-admin-rebuilt/platform-admin", "保留 Nginx；Phase 2 后 Nginx→Gateway"],
        ["数据范围", "DataScopeService、各 Mapper 的 storeIds 参数（近期 DataScope/MERCHANT_OWNER 专项已覆盖）", "保留并跨服务传播；每个服务二次校验"],
        ["现有异步表", "outbox_event（V2 表存在但未用）、@Scheduled 任务（HandoffTimeoutTask、UserRefundTask 等）", "Phase 4 启用 Outbox/RabbitMQ + ShedLock"],
        ["评测资产", "ai_eval_case（225）、regression 200/acceptance 24、AiOpsService、eval scripts", "Phase 3 保留在 ai-service，拆前/拆后都跑一遍对比"],
        ["容器/部署", "Dockerfile、docker compose 四服务、Actuator、GitHub Actions 本地文件", "Phase 2 加 gateway/nacos；Phase 4 加 rabbitmq；Phase 5 完整 CI/监控"],
    ],
    widths=[3.2, 8.2, 5.4],
)

# ---------------- 第 5 章 ----------------
add_h1(doc, "第 5 章 风险、反模式与数据安全")
add_h2(doc, "5.1 常见反模式清单")
add_bullets(doc, [
    ("分布式单体 Distributed Monolith：", "服务拆了，但部署必须一起上、接口强耦合、一个改动全链路发布；比单体更糟。避免方法：按业务边界独立、契约化、每阶段验证单服务可独立启动。"),
    ("共享数据库 + 跨服务 JOIN：", "把“微服务”建在同一个 schema/同一个大表上，所有服务直接读写同一批表；边界形同虚设。避免方法：每表一个主人、独立 schema、API/事件交互。"),
    ("过度细粒度：", "按实体或接口拆服务，导致一个页面调用 10 个服务、网络延迟和失败率暴涨。避免方法：以业务能力为粒度，先粗后细。"),
    ("无边界同步调用链：", "A→B→C→D→E 全部同步，任何一环抖动整条挂掉。避免方法：预算超时、熔断、降级、缓存、非必要改事件。"),
    ("没有幂等的重试：", "Feign 超时后自动重试写接口、MQ 重复投递不处理，造成重复订单/重复补偿。必须有 Idempotency-Key、唯一约束、消费幂等表。"),
    ("忽略数据范围跨服务传播：", "只在网关验了登录，下游直接信客户端头/不校验商户门店，导致跨商户数据泄露。保留 DataScopeService 并二次校验。"),
    ("无观测的分布式排障：", "没有 traceId、没有指标，出问题只能猜。先补 Micrometer/Prometheus/日志，再拆。"),
    ("定时任务/WebSocket 单机假设：", "多实例下双跑、会话丢失。ShedLock + Redis Pub/Sub/MQ 广播 + 幂等。"),
    ("测试与部署缺失：", "拆前没测试基线，拆完不知哪里回归。保留 AI 225 题、关键接口 smoke、Playwright 页面检查、压测基线。"),
    ("大爆炸迁移 Big Bang：", "一次性全部拆完切换。要按阶段、按功能开关、可回退；先在 staging/测试环境验证再切 Nginx。"),
])

add_h2(doc, "5.2 本项目的权限/数据隔离特别提醒")
add_para(doc, "近期项目已经完成了 MERCHANT_OWNER 数据隔离和知识库作用域/有效期，这两项在微服务下更容易丢，需要特别注意：")
add_bullets(doc, [
    ("服务间传递的是身份与范围，不是信任：", "Gateway 不能让下游读取客户端伪造的 X-Merchant-Id；内部调用必须有短时签名/校验。"),
    ("每个服务保留自己的 DataScope 校验：", "trade-service 对订单/菜单/报表、ai-service 对 AI 工具和知识检索、support-service 对工单和客服查询，都要按当前角色/商户/门店过滤。"),
    ("AI 知识库：", "V56 的全局/商户/门店/有效期语义必须在 ai-service 中保留；工具调用 trade 只读接口时传当前门店上下文；不要泄漏其他商户订单/菜单。"),
    ("审计：", "跨服务调用写审计/日志时带 traceId、role、后续可追踪；AI 写操作（审批）仍需人工确认。"),
    ("密钥与密钥轮换：", "AI API Key、JWT secret、内部签名密钥分别管理；不要在日志/错误信息中打印；定期轮换并支持旧 token 短时过渡。"),
])

add_h2(doc, "5.3 拆分前检查表")
add_table(
    doc,
    ["检查问题", "通过标准"],
    [
        ["服务能否单独启动/部署？", "有独立启动类、独立配置、独立 health check；停掉它不影响其他核心业务（可降级）。"],
        ["数据边界清楚吗？", "表的唯一归属服务明确；跨服务数据通过 API/事件；无跨 schema JOIN。"],
        ["接口和事件契约写清了吗？", "OpenAPI/事件 schema 有版本号；调用方有超时/重试/幂等设计。"],
        ["权限与数据范围会传播吗？", "JWT/内部签名/DataScope 规则在网关、服务、AI 工具三层都校验；有越权测试。"],
        ["监控与排障够吗？", "有 metrics、结构化日志、traceId、告警；能定位跨服务慢请求/失败。"],
        ["如何验证没回归？", "现有 225 题评测、关键接口 smoke、Playwright 页面测试、状态机测试通过。"],
        ["出错如何回滚？", "路由切换/功能开关可退回旧链路；数据库迁移可向前兼容；有备份与恢复演练。"],
        ["团队/自己能否长期维护？", "运维文档、启动脚本、本地 Compose、CI 完整；不依赖某个人的记忆。"],
    ],
    widths=[4.5, 12.3],
)

# ---------------- 第 6 章 ----------------
add_h1(doc, "第 6 章 学习路线与常见问答")
add_h2(doc, "6.1 四周学习路线（零基础）")
add_table(
    doc,
    ["周次", "学习内容", "动手目标"],
    [
        ["第 1 周", "微服务基础概念、HTTP/REST、Maven、Spring Boot、Docker 基础；Nacos、Spring Cloud Gateway、OpenFeign",
         "用 Compose 启动 Nacos；写两个最小服务（user-service/order-service）注册到 Nacos；用 Gateway 路由；Feign 互调；理解注册中心/配置中心"],
        ["第 2 周", "消息队列 RabbitMQ、Outbox、幂等消费；Resilience4j（超时/重试/熔断/限流）",
         "实现“下单成功 → 发事件 → 第二个服务消费并幂等落库”；模拟消费者失败重试；测超时降级"],
        ["第 3 周", "Docker 镜像、Compose、GitHub Actions；Prometheus + Grafana + Actuator；SkyWalking/OTel 概念",
         "把 min demo 容器化、CI 构建并推送镜像；暴露指标并画图；给自己项目写阶段 0/1 的模块边界与测试基线"],
        ["第 4 周", "回到真香外卖项目：模块化单体 → Gateway/Nacos → AI 服务试点；总结取舍",
         "完成阶段 2/3 的小范围试点；记录评测结果与延迟对比；准备面试讲述“为什么这样拆、怎么验证”"],
    ],
    widths=[1.7, 8.0, 7.1],
)
add_h2(doc, "6.2 面试常见问题（结合本项目）")
add_table(
    doc,
    ["问题", "回答要点（结合本项目）"],
    [
        ["为什么使用微服务？什么时候不用？", "业务域独立、需要独立伸缩/发布时用；小团队/需求不定先模块化单体。真香外卖现为单体，建议渐进拆分，不为了拆而拆。"],
        ["Nacos 和 Eureka 区别？", "Nacos 注册+配置一体、支持下发配置、心跳/健康检查、AP/CP 模式；Eureka 传统注册中心、已进入维护状态。项目用 Nacos 更省运维。"],
        ["Gateway 和 Nginx 区别？", "Nginx 是通用反向代理/静态+7层负载；Gateway 面向微服务 API 路由、鉴权、限流、服务发现集成。本项目 Nginx 保留静态和入口，Gateway 做 API 网关。"],
        ["Feign / Dubbo / gRPC 怎么选？", "Feign 适合 Spring HTTP/JSON、开发快；Dubbo 性能/治理强但重；gRPC 跨语言/高性能。项目内部接口不密集，先 Feign+LoadBalancer。"],
        ["MQ 如何保证不丢/不重复？", "生产者 confirm、Broker 持久化、消费者手动 ACK、失败重试/DLQ；业务用 Outbox 保证原子性；消费端用 eventId/业务唯一键幂等。"],
        ["为什么不用 Seata/分布式事务？", "交易核心保留在同一个 trade 服务本地事务；跨服务只做最终一致（Outbox+MQ+Saga补偿）。Seata 复杂度和风险不值得，必要时可做小实验了解。"],
        ["配置中心/注册中心挂了怎么办？", "客户端缓存实例列表和配置可短时兜底；多节点部署 Nacos；监控告警；网关/服务重试与降级；关键服务本地缓存。"],
        ["拆分过程中如何保证不回归？", "保留 225 题评测（acceptance/regression）、接口 smoke、Playwright 页面检查、状态机测试；每阶段可回滚；灰度路由逐步切量。"],
        ["AI 服务怎么和业务服务配合？", "AI 服务通过 Feign 调用 trade 内部只读接口，带签名数据范围；工具写操作审批+幂等；返回结果用引用校验；超时降级，避免阻塞点餐链路。"],
        ["数据如何拆？共享数据库不行吗？", "微服务要数据自治，避免跨服务 JOIN；可先同 MySQL 实例分 schema、独立账号，再演进到独立库；报表用读模型/事件同步。"],
    ],
    widths=[4.2, 12.6],
)

# ---------------- 附录 ----------------
add_h1(doc, "附录")
add_h2(doc, "附录 A 术语表")
add_table(
    doc,
    ["术语", "通俗解释"],
    [
        ["单体 Monolith", "所有功能打在一个包里、一个进程运行、通常共用一个数据库"],
        ["微服务 Microservices", "按业务边界拆分出的多个可独立部署/持有数据的服务，通过网络协作"],
        ["SOA", "面向服务架构，强调通过企业服务总线集成，通常较重"],
        ["API 网关", "系统统一入口，负责路由、鉴权、限流、协议转发"],
        ["注册中心", "服务通讯录：记录服务实例地址与健康状态"],
        ["配置中心", "集中管理各环境配置并支持动态下发"],
        ["OpenFeign", "Spring Cloud 的声明式 HTTP 客户端，像调用本地接口一样调用远程服务"],
        ["负载均衡", "把请求分发给多个服务实例（轮询/随机/最少连接等）"],
        ["熔断", "下游连续失败时暂时停止调用并走降级，防止故障扩散"],
        ["限流", "限制某接口/用户的请求速率，保护系统"],
        ["降级", "主能力不可用时提供简化/兜底回答，保证主流程可用"],
        ["MQ 消息队列", "异步通信中间件，生产者发消息、消费者按能力消费，支持重试与解耦"],
        ["Outbox 模式", "业务事务同库写 outbox 表，再由中继可靠发 MQ，避免“事务与消息不一致”"],
        ["幂等", "同一请求/消息执行一次与多次的结果一致（常靠唯一键/幂等表）"],
        ["分布式事务", "跨多个服务/数据源的事务一致性问题解决方案（2PC/TCC/Saga/Seata 等）"],
        ["Saga", "把长事务拆为多个本地事务，失败时逐步执行补偿"],
        ["TCC", "Try 预留、Confirm 确认、Cancel 取消三阶段事务模式"],
        ["可观测性", "通过指标、日志、链路追踪了解系统运行状态"],
        ["链路追踪", "给请求分配 traceId，记录跨服务调用路径与各段耗时"],
        ["Prometheus/Grafana", "指标采集与可视化/告警组合"],
        ["SkyWalking/OTel", "链路追踪/遥测框架（OpenTelemetry 是标准化方案）"],
        ["Docker/Compose", "容器镜像与本地多容器编排"],
        ["Kubernetes", "生产级容器编排，自动扩缩容、滚动更新、自愈"],
        ["服务网格", "把流量治理、mTLS 等能力下沉到基础设施（Istio/Linkerd 等）"],
    ],
    widths=[4.0, 12.8],
)
add_h2(doc, "附录 B 一句话选型速记")
add_table(
    doc,
    ["你要解决的问题", "先想什么工具", "本项目建议"],
    [
        ["统一入口、鉴权前置、限流", "Spring Cloud Gateway / Nginx", "Nginx + Gateway"],
        ["服务发现与配置", "Nacos / Eureka / Consul", "Nacos"],
        ["服务间调用", "OpenFeign / RestClient / Dubbo / gRPC", "OpenFeign + LoadBalancer"],
        ["下游慢/挂了怎么办", "Resilience4j / Sentinel", "Resilience4j 为主"],
        ["异步、重试、解耦", "RabbitMQ / RocketMQ / Kafka", "RabbitMQ + Outbox"],
        ["跨服务一致性", "Outbox + MQ + Saga / Seata / TCC", "Outbox + MQ + Saga，不优先 Seata"],
        ["多实例并发控制/防重", "DB 唯一索引/CAS → Redis Lua/Redisson → 分布式锁", "数据库优先 + Redis 辅助"],
        ["多实例定时任务", "ShedLock / XXL-Job / 延迟队列", "ShedLock + MQ 延迟队列"],
        ["多实例 WebSocket", "Redis Pub/Sub / MQ 广播 / 粘性会话", "Redis Pub/Sub"],
        ["监控、告警、排障", "Actuator+Micrometer+Prometheus+Grafana；SkyWalking/OTel", "先指标+日志，再链路"],
        ["部署与 CI/CD", "Docker/Compose → K8s；GitHub Actions/Jenkins", "Compose + GitHub Actions，K8s 后置"],
    ],
    widths=[4.2, 6.6, 6.0],
)
add_h2(doc, "附录 C 本项目逐阶段验收清单")
add_bullets(doc, [
    ("阶段 0：", "生成基线 tag；保存数据库备份；确认 Flyway V56；225 题评测结果记录；CI 构建通过。"),
    ("阶段 1：", "模块边界文档与包结构调整完成；ArchUnit 规则通过；无跨模块直接 Mapper 调用；全套关键接口/评测基线不回退。"),
    ("阶段 2：", "Nacos 服务列表可见 monolith 实例；Gateway 路由所有四端 API 正常；Nginx→Gateway→后端链路成功；健康检查/指标可达；回退直连可执行。"),
    ("阶段 3：", "AI 服务独立启动并注册；225 题评测不回退（regression/acceptance 记录更新）；业务接口不依赖 AI 可用；跨服务数据范围越权测试通过；Feign 超时降级有效。"),
    ("阶段 4：", "support-service 双实例下 WebSocket 消息互通（Redis Pub/Sub）；Outbox 事件可靠投递/幂等消费；定时任务不重复；MQ 死信告警可模拟；订单主链不受影响。"),
    ("阶段 5：", "Grafana 关键大盘与告警；traceId 贯穿 Gateway→服务→MQ；镜像 CI 构建推送；回滚脚本；压测报告与瓶颈结论。"),
])

add_h2(doc, "附录 D 参考资料与官方文档")
add_para(doc, "本报告的概念与工具名称基于公开通用知识整理；实际落地前请查阅对应版本的官方文档与兼容性矩阵：Spring Cloud Gateway、Spring Cloud OpenFeign、Spring Cloud LoadBalancer、Nacos、Resilience4j、RabbitMQ、Prometheus、Grafana、Micrometer、SkyWalking / OpenTelemetry、Docker Compose、GitHub Actions、Spring Boot/Spring Cloud 官方版本兼容说明。")
add_para(doc, "（完）", size=9, color=GRAY)

doc.save(DOCX_PATH)
print("SAVED", DOCX_PATH)
