# -*- coding: utf-8 -*-
from PIL import Image, ImageDraw, ImageFont
from pathlib import Path
import math

OUT = Path(r"D:\ai_delivery_platform\docs\reports\assets\agent_workflow\target_workflow_graph.png")
FONT = r"C:\Windows\Fonts\msyh.ttc"
FONT_B = r"C:\Windows\Fonts\msyhbd.ttc"


def f(sz, bold=False):
    return ImageFont.truetype(FONT_B if bold else FONT, sz)


def wrap(text, font, max_w, draw):
    lines, cur = [], ""
    for ch in text:
        if ch == "\n":
            lines.append(cur); cur = ""; continue
        if draw.textlength(cur + ch, font=font) <= max_w:
            cur += ch
        else:
            lines.append(cur); cur = ch
    if cur:
        lines.append(cur)
    return lines


def box(d, x, y, w, h, title, lines, fill="#FFFFFF", outline="#0F5132", title_color="#0F5132",
        body_color="#1F2D27", title_size=28, body_size=19, accent=None, body_bold=False):
    d.rounded_rectangle((x, y, x + w, y + h), radius=16, fill=fill, outline=outline, width=3)
    if accent:
        d.rectangle((x, y, x + 10, y + h), fill=accent)
    d.text((x + 18, y + 10), title, font=f(title_size, True), fill=title_color)
    ty = y + 10 + title_size + 12
    for text in lines:
        for line in wrap(text, f(body_size, body_bold), w - 32, d):
            d.text((x + 18, ty), line, font=f(body_size, body_bold), fill=body_color)
            ty += int(body_size * 1.45)


def arrow(d, p1, p2, color="#5E6B64", width=4, dash=False):
    x1, y1 = p1; x2, y2 = p2
    ang = math.atan2(y2 - y1, x2 - x1)
    if dash:
        dist = math.hypot(x2 - x1, y2 - y1)
        segs = int(dist // 18)
        for i in range(segs):
            if i % 2 == 0:
                a = (x1 + (x2 - x1) * i / max(segs,1), y1 + (y2 - y1) * i / max(segs,1))
                b = (x1 + (x2 - x1) * (i + 1) / max(segs,1), y1 + (y2 - y1) * (i + 1) / max(segs,1))
                d.line((a, b), fill=color, width=width)
    else:
        d.line((p1, p2), fill=color, width=width)
    s = 16
    a1, a2 = ang + 2.8, ang - 2.8
    d.polygon([(x2, y2), (x2 + s * math.cos(a1), y2 + s * math.sin(a1)),
               (x2 + s * math.cos(a2), y2 + s * math.sin(a2))], fill=color)


def main():
    W, H = 2000, 1200
    img = Image.new("RGB", (W, H), "#F7FAF8")
    d = ImageDraw.Draw(img)
    d.rectangle((0, 0, W, 140), fill="#0B3B27")
    d.text((60, 30), "目标态：可中断、可恢复、可审计的多 Agent 工作流", font=f(44, True), fill="#FFFFFF")
    d.text((62, 92), "实线=控制流；右侧=持久化/观测/开关/验收。推荐用 Spring AI Alibaba Graph 实现 StateGraph，备选自研轻量图引擎。", font=f(23), fill="#C6D8BF")

    # main top flow
    y1, h1 = 180, 100
    box(d, 40, y1, 280, h1, "入口与对话状态", ["路由 WORKFLOW 进入", "userId / storeId 显式入 State"], fill="#EAF3EE", title_size=26, body_size=18)
    box(d, 380, y1, 300, h1, "StateGraph 起点", ["load_state + route", "会话/槽位/约束/错误放入 State"], fill="#FFFFFF", title_size=26, body_size=18)
    box(d, 760, y1, 300, h1, "Plan 节点", ["LLM 产出子任务清单", "专家角色上限 3 + 预算/超时"], fill="#EAF2FC", title_size=26, body_size=18)
    box(d, 1140, y1, 300, h1, "条件分发", ["复杂/需 RAG/需人工→分支", "简单→直接 TOOL/RAG"], fill="#FFF6DC", title_size=26, body_size=18)
    for a, b in ((320, 380), (680, 760), (1060, 1140)):
        arrow(d, (a, y1 + 50), (b, y1 + 50))

    # expert row
    d.text((40, 315), "并行专家子图（每个专家是独立节点；角色工具白名单由注入层 + 服务端 ToolGuard 双层校验）", font=f(22, True), fill="#0F5132")
    ex = [
        ("ORDER 专家", ["查订单/金额/明细", "getLatestOrder → 读事实"]),
        ("REFUND 专家", ["售后规则/退款建议", "规则检索 + 订单状态"]),
        ("MENU 专家", ["菜品/套餐/库存", "searchMenu → 受控查询"]),
        ("URGE 专家", ["配送/催单可行性", "订单与任务事实"]),
        ("RAG 专家（可选）", ["政策/知识/引用", "混合检索 + Citation"]),
    ]
    xs = [40, 308, 576, 844, 1112]
    ey, eh, ew = 355, 150, 250
    # distribution bus
    bus_y = 332
    d.line((1140 + 150, y1 + 100, 1140 + 150, bus_y), fill="#C98A00", width=4)
    d.line((40 + ew / 2, bus_y, 1112 + ew / 2, bus_y), fill="#C98A00", width=4)
    for i, (title, lines) in enumerate(ex):
        x = xs[i]
        arrow(d, (x + ew / 2, bus_y), (x + ew / 2, ey), color="#C98A00", width=4)
        box(d, x, ey, ew, eh, title, lines, fill="#F2F8F4" if i % 2 == 0 else "#FFFFFF", title_size=24, body_size=17)

    # compose / validate / branch / return
    box(d, 40, 565, 520, 105, "Compose → Validate", ["汇总各专家结果（优先级/冲突裁决）；AnswerVerifier、权限、越界和关键词校验"],
        fill="#FFFFFF", title_size=27, body_size=18)
    # arrows from expert middle to compose
    for i, x in enumerate(xs):
        arrow(d, (x + ew / 2, ey + eh), (260 + i * 25, 565), color="#5E6B64", width=3)
    arrow(d, (565, 617), (650, 617), color="#5E6B64", width=4)
    box(d, 650, 565, 330, 105, "条件判定", ["通过→返回；失败→降级/重试", "高风险动作→human_gate 人工介入"],
        fill="#FFF6DC", title_size=27, body_size=18)
    arrow(d, (985, 617), (1040, 617), color="#5E6B64", width=4)
    box(d, 1040, 565, 330, 105, "返回 / 恢复协议", ["answer + traceId + status", "可重放、可评估、可对比"], fill="#EAF2FC", title_size=27, body_size=18)
    arrow(d, (790, 670), (790, 745), color="#C98A00", width=4)
    box(d, 560, 745, 470, 105, "human_gate 人工节点", ["暂停并登记 agent_workflow_human_task；审批/补充后 resume；超时自动关闭；重复 resume 幂等"],
        fill="#FFE8C7", outline="#C98A00", title_color="#7A4D00", title_size=27, body_size=17)
    arrow(d, (560, 797), (500, 797), color="#C98A00", width=4)
    box(d, 60, 745, 440, 105, "结束 / 返回前端", ["answer + traceId + status", "记录最终结果与耗时"], fill="#0B3B27", outline="#0B3B27", title_color="#FFFFFF", body_color="#FFFFFF", title_size=27, body_size=18)

    # right support column
    rx, rw = 1490, 450
    d.text((rx, 165), "支撑层（不是控制流，决定“可恢复/可观测/可回退”）", font=f(21, True), fill="#1D4F73")
    box(d, rx, 200, rw, 180, "MySQL 持久化（V57）", ["agent_workflow_run / checkpoint", "agent_workflow_node_run", "agent_workflow_human_task", "每节点后写 checkpoint，崩溃可续跑"],
        fill="#EAF2FC", outline="#1D4F73", title_color="#1D4F73", title_size=25, body_size=17)
    box(d, rx, 410, rw, 170, "可观测 / 运营页", ["traceId + runId + 节点耗时/状态/重试次数", "失败节点的异常与回退路径", "支持按版本/用户/门店筛选与回放对比"],
        fill="#EAF2FC", outline="#1D4F73", title_color="#1D4F73", title_size=25, body_size=17)
    box(d, rx, 610, rw, 150, "特性开关与回退", ["sky.ai.workflow.engine = custom | graph", "shadow=true 时双跑记录差异", "graph 异常自动回退 custom 并记 FALLBACK 日志"],
        fill="#EAF3EE", title_size=25, body_size=17)
    box(d, rx, 790, rw, 170, "测试与验收", ["225 题分层评测不回退（回归/验收/在线）", "重启续跑、重复 resume 幂等", "越权工具被服务端拒绝", "human_gate 超时与审批通过两条路径"],
        fill="#FFF6DC", title_size=25, body_size=17)
    # dashed links to support
    arrow(d, (1440, 235), (rx, 250), color="#1D4F73", width=3, dash=True)
    arrow(d, (1440, 590), (rx, 500), color="#1D4F73", width=3, dash=True)
    arrow(d, (1440, 615), (rx, 680), color="#1D4F73", width=3, dash=True)

    d.rounded_rectangle((40, 890, 1400, 1115), radius=16, fill="#FFFFFF", outline="#C9D7CE", width=3)
    d.text((65, 910), "关键流程（对应设计说明书的章节）", font=f(25, True), fill="#0F5132")
    notes = [
        "① 入口：AgentRouter 命中 WORKFLOW → WorkflowHandler → 新建 workflow_run / 线程版本；State 显式包含 userId/storeId，不依赖 ThreadLocal。",
        "② Plan + 分发：LLM 只输出子任务/角色/预算；条件边由代码控制；不可将写操作直接交给专家或模型。",
        "③ 节点执行：每个专家节点从 State 取输入、调用自己的 ToolCallback 白名单；失败按重试次数策略继续/跳过并记 node_run。",
        "④ 汇总校验：Compose 只做事实汇总；Validate 失败按降级策略返回；human_gate 走审批/补充/超时/幂等恢复。",
        "⑤ 结束：返回 answer + traceId + status；保留 checkpoint 支持回放与评估；旧 custom 引擎可一键回退。",
    ]
    ty = 958
    for n in notes:
        d.text((70, ty), n, font=f(19), fill="#1F2D27")
        ty += 30
    d.text((60, 1140), "提示：本图为设计目标，不代表已经实现的代码；实际实施以《设计需求与实施步骤说明书》的 Phase 0~7 为准。", font=f(20), fill="#5E6B64")
    img.save(OUT)


if __name__ == "__main__":
    main()
    print("saved", OUT)
