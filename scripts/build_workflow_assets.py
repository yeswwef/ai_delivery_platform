# -*- coding: utf-8 -*-
from PIL import Image, ImageDraw, ImageFont
from pathlib import Path

OUT = Path(r"D:\ai_delivery_platform\docs\reports\assets\agent_workflow")
OUT.mkdir(parents=True, exist_ok=True)

FONT = r"C:\Windows\Fonts\msyh.ttc"
FONT_B = r"C:\Windows\Fonts\msyhbd.ttc"


def f(size, bold=False):
    return ImageFont.truetype(FONT_B if bold else FONT, size)


def wrap(text, font, max_w, draw):
    lines = []
    cur = ""
    for ch in text:
        if ch == "\n":
            lines.append(cur)
            cur = ""
            continue
        if draw.textlength(cur + ch, font=font) <= max_w:
            cur += ch
        else:
            lines.append(cur)
            cur = ch
    if cur:
        lines.append(cur)
    return lines


def box(draw, xy, title, body, fill="#FFFFFF", outline="#0F5132", title_color="#0F5132",
        body_color="#1F2D27", radius=22, title_size=34, body_size=25, pad=28, accent=None,
        title_bold=True, body_bold=False):
    x, y, w, h = xy
    draw.rounded_rectangle((x, y, x + w, y + h), radius=radius, fill=fill, outline=outline, width=4)
    if accent:
        draw.rounded_rectangle((x, y, x + 12, y + h), radius=6, fill=accent)
    draw.text((x + pad, y + 24), title, font=f(title_size, title_bold), fill=title_color)
    ty = y + 24 + title_size + 24
    for line in wrap(body, f(body_size, body_bold), w - pad * 2, draw):
        draw.text((x + pad, ty), line, font=f(body_size, body_bold), fill=body_color)
        ty += int(body_size * 1.42)


def arrow(draw, start, end, color="#5E6B64", width=5, dash=False):
    (x1, y1), (x2, y2) = start, end
    import math
    if dash:
        dx, dy = x2 - x1, y2 - y1
        L = math.hypot(dx, dy)
        n = int(L // 20)
        for i in range(n):
            if i % 2 == 0:
                p1 = (x1 + dx * i / n, y1 + dy * i / n)
                p2 = (x1 + dx * (i + 1) / n, y1 + dy * (i + 1) / n)
                draw.line((p1, p2), fill=color, width=width)
    else:
        draw.line((start, end), fill=color, width=width)
    ang = math.atan2(y2 - y1, x2 - x1)
    a1 = ang + 2.75
    a2 = ang - 2.75
    s = 20
    draw.polygon([(x2, y2), (x2 + s * math.cos(a1), y2 + s * math.sin(a1)),
                  (x2 + s * math.cos(a2), y2 + s * math.sin(a2))], fill=color)


def build_map():
    W, H = 1900, 1120
    img = Image.new("RGB", (W, H), "#F5F8F6")
    d = ImageDraw.Draw(img)
    d.rectangle((0, 0, W, 170), fill="#0B3B27")
    d.text((70, 40), "多 Agent 工作流升级地图：五个不足 → 五项改造", font=f(46, True), fill="#FFFFFF")
    d.text((72, 108), "本图对应报告第 2~4 章；不是重写整个系统，而是在现有 Spring Boot 单体中按层替换/叠加", font=f(25), fill="#C6D8BF")

    # 5 rows: problem -> target -> tech -> effect
    xs = [60, 500, 980, 1460]
    heads = ["今天的问题", "要升级成什么", "对应技术 / 组件", "验收后的效果"]
    hw = [400, 440, 440, 380]
    for x, w, h in zip(xs, hw, heads):
        d.rounded_rectangle((x, 200, x + w, 252), radius=12, fill="#0F5132")
        d.text((x + 18, 211), h, font=f(26, True), fill="#FFFFFF")

    rows = [
        ("写死的 Supervisor-Specialist\n没有条件边、循环、动态并行分支",
         "真实状态图：节点 + 条件边\n重试/退回/动态子任务",
         "Spring Cloud Alibaba Graph\nStateGraph + 节点/边/条件路由", "图能表达复杂流程\n行为可解释可导出"),
        ("只有最终 trace_json\n无节点级 checkpoint",
         "每个节点执行完落一次状态\n进程重启后从断点续跑",
         "状态对象（JSON）+ MySQL\ncheckpoint 表 + 恢复接口", "重启可续跑\n重复 resume 幂等"),
        ("HITL 弱：人工介入\n只能靠前端审批页面",
         "工作流内建 human_gate 节点\n暂停—审批/补充—恢复",
         "agent_workflow_human_task\n审批结果回调 + 超时处理", "高风险动作必过人工\n全过程可审计"),
        ("所有专家共用同一套工具\n角色约束主要靠 Prompt",
         "每个角色只拿自己的工具\n服务端再校验一次",
         "ToolRegistry 白名单映射\n按角色注入 ToolCallback + ToolGuard", "越权工具被服务端拒绝\nPrompt 注入难越界"),
        ("节点级可观测只有一段\n最终 trace_json，排障难",
         "节点级运行记录 + 时间线\n指标 + 告警",
         "agent_workflow_node_run 表\ntraceId / 耗时 / 状态 + 运营页", "失败节点一眼定位\n支持回归对比"),
    ]
    y = 270
    for i, (p, g, t, e) in enumerate(rows):
        h = 145
        fill = "#FFFFFF" if i % 2 == 0 else "#F2F8F4"
        colors = ["#8A3B12", "#0F5132", "#1D4F73", "#7A4D00"]
        for j, (x, w, text) in enumerate(zip(xs, hw, (p, g, t, e))):
            d.rounded_rectangle((x, y, x + w, y + h), radius=16, fill=fill,
                                outline="#7FA58E" if j != 0 else "#D2A45B", width=3)
            body_color = "#1F2D27"
            lines = []
            for seg in text.split("\n"):
                lines.extend(wrap(seg, f(22, False) if j != 1 else f(22, True), w - 32, d))
            ty = y + 15
            for line in lines[:4]:
                d.text((x + 16, ty), line, font=f(22, bool(j == 1)), fill=body_color if j != 0 else "#7A3010")
                ty += 31
        # arrows between columns
        for j in range(3):
            sx = xs[j] + hw[j] + 8
            ex = xs[j + 1] - 8
            cy = y + h / 2
            arrow(d, (sx, cy), (ex, cy), color="#C98A00" if j == 0 else "#5E6B64", width=4)
        y += h + 14

    d.text((70, 1065), "推荐先修“工具隔离 + 节点可观测”，再做图编排与 checkpoint；HITL 可与审批队列共用一套人工任务模型。",
           font=f(22), fill="#5E6B64")
    img.save(OUT / "workflow_gap_map.png")


def build_graph():
    W, H = 2000, 1250
    img = Image.new("RGB", (W, H), "#F7FAF8")
    d = ImageDraw.Draw(img)
    d.rectangle((0, 0, W, 150), fill="#0B3B27")
    d.text((70, 36), "目标态：可中断、可恢复、可审计的多 Agent 工作流", font=f(44, True), fill="#FFFFFF")
    d.text((72, 98), "实线=控制流；橙色=人工；虚线=持久化/观测。技术选型以 Spring AI Alibaba Graph 为试点参考，自研引擎为备选。", font=f(24), fill="#C6D8BF")

    # top row
    box(d, (50, 190, 230, 110), "用户消息", "H5 / 商家 AI 参谋\nuserId · storeId · conversationId", fill="#FFFFFF", body_size=20, title_size=30)
    arrow(d, (280, 245), (350, 245))
    box(d, (350, 190, 270, 110), "上下文与权限装载", "JWT/会话 · slot\n数据范围 DataScope", fill="#EAF3EE", body_size=20, title_size=29)
    arrow(d, (620, 245), (690, 245))
    box(d, (690, 190, 250, 110), "路由 / 规则优先", "DIRECT RAG TOOL\nWORKFLOW CLARIFY HANDOFF", fill="#EAF2FC", body_size=18, title_size=29)
    arrow(d, (940, 245), (1010, 245))
    box(d, (1010, 190, 300, 110), "工作流入口", "StateGraph 开始\n建 runId / 线程版本", fill="#FFF6DC", body_size=19, title_size=29)

    # planner + parallel experts
    box(d, (1040, 360, 270, 100), "Plan 节点", "LLM 产出子任务/角色\n最多 3 个专家槽", fill="#FFFFFF", body_size=19, title_size=29)
    arrow(d, (1160, 300), (1160, 360))
    arrow(d, (1170, 460), (1170, 520))
    d.text((1190, 480), "条件边：是否复杂 / 角色数 / 是否需人工", font=f(19), fill="#5E6B64")

    ex_x = [80, 455, 830, 1205, 1580]
    ex_titles = ["ORDER 专家", "REFUND 专家", "MENU 专家", "URGE 专家", "RAG 专家（可选）"]
    ex_bodies = ["订单状态 / 金额 / 明细\n工具：getLatestOrder…", "售后规则与退款建议\n工具：规则检索 / 状态",
                 "菜品 / 套餐 / 库存\n工具：searchMenu…", "催单可行性 / 话术\n工具：配送服务查询", "政策/规则检索\n工具：混合检索 + 引用"]
    for i, (x, t, b) in enumerate(zip(ex_x, ex_titles, ex_bodies)):
        box(d, (x, 540, 320, 170), t, b, fill="#F2F8F4" if i % 2 == 0 else "#FFFFFF",
            title_size=28, body_size=18, outline="#0F5132")
        arrow(d, (x + 160, 520), (x + 160, 540), color="#C98A00", width=4)
    d.text((70, 500), "并行分发（受控多专家，每角色独立工具白名单）", font=f(22, True), fill="#0F5132")

    # merge/compose
    d.text((1920, 630), "", font=f(1))
    box(d, (850, 760, 320, 95), "Compose 汇总", "优先级 / 冲突裁决\n短答案 1-3 句 ≤120 字", fill="#FFFFFF", title_size=29, body_size=18)
    for x in ex_x:
        arrow(d, (x + 160, 710), (x + 160, 810), color="#5E6B64", width=3)
    arrow(d, (840, 810), (850, 810), color="#5E6B64", width=3)
    arrow(d, (1170, 855), (1170, 900))

    box(d, (1020, 900, 300, 95), "Validate 校验", "AnswerVerifier\n权限 / 事实 / 越界检查", fill="#EAF3EE", title_size=28, body_size=18)
    arrow(d, (1320, 947), (1420, 947))
    box(d, (1420, 900, 220, 95), "条件判定", "正常→返回\n高风险→human_gate", fill="#FFF6DC", title_size=28, body_size=18)
    arrow(d, (1530, 995), (1530, 1045))
    box(d, (1370, 1045, 330, 110), "human_gate 人工节点", "暂停 · 审批/补充 · 超时\n审批通过后 resume / 拒绝", fill="#FFE8C7", outline="#C98A00", title_color="#7A4D00", title_size=27, body_size=18)
    arrow(d, (1420, 1100), (1260, 1100))
    box(d, (850, 1045, 390, 110), "结束 / 返回前端", "answer + traceId + status\n可回放 / 可评估", fill="#0B3B27", outline="#0B3B27", title_color="#FFFFFF", body_color="#FFFFFF", title_size=28, body_size=18)

    # right side persistence / observability
    box(d, (1660, 380, 290, 150), "MySQL 持久化", "workflow_run\ncheckpoint / human_task\nnode_run", fill="#EAF2FC", outline="#1D4F73", title_color="#1D4F73", title_size=27, body_size=18)
    box(d, (1660, 700, 290, 140), "可观测 / 运营页", "traceId · 节点耗时\n失败原因 · 回归对比", fill="#EAF2FC", outline="#1D4F73", title_color="#1D4F73", title_size=27, body_size=18)
    arrow(d, (1290, 410), (1660, 455), color="#1D4F73", width=3, dash=True)
    arrow(d, (1660, 770), (1170, 700), color="#1D4F73", width=3, dash=True)
    d.text((1650, 600), "每个节点后写 checkpoint /\nnode_run（异常也记录）", font=f(19), fill="#1D4F73")

    # feature flag note
    d.rounded_rectangle((60, 900, 760, 1155), radius=18, fill="#FFFFFF", outline="#C9D7CE", width=3)
    d.text((85, 920), "上线开关与回退", font=f(27, True), fill="#0F5132")
    notes = ["sky.ai.workflow.engine = custom | graph", "sky.ai.workflow.shadow = true  → 影子对比",
             "graph 失败回退 custom 引擎并记录 FALLBACK", "V57 先只建表不替换入口，灰度后再切路由",
             "旧 custom 代码 7 天内保留，可一键回退"]
    ty = 968
    for n in notes:
        d.text((90, ty), "• " + n, font=f(21), fill="#1F2D27")
        ty += 34

    img.save(OUT / "target_workflow_graph.png")


if __name__ == "__main__":
    build_map()
    build_graph()
    print("saved", OUT)
