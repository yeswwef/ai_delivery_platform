import markdown, pathlib

md_path = pathlib.Path(r'D:\ai_delivery_platform\docs\plans\多门店需求变更说明-v1.1.md')
out_html = pathlib.Path(r'D:\ai_delivery_platform\docs\plans\multi-store-srs-v11.html')

md = markdown.Markdown(extensions=['tables', 'fenced_code', 'toc'])
body = md.convert(md_path.read_text(encoding='utf-8'))
toc = md.toc

html = f'''<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8">
<title>多门店需求变更说明 v1.1</title>
<style>
@page {{ size: A4; margin: 18mm 16mm 18mm; }}
* {{ box-sizing: border-box; }}
body {{ font-family: "Microsoft YaHei", "PingFang SC", "Noto Sans SC", sans-serif; font-size: 10pt; line-height: 1.75; color: #1f2937; margin: 0; }}
.cover {{ height: 255mm; background: linear-gradient(145deg,#101827 0%,#182338 55%,#2b2114 100%); color:#fff; border-radius: 4mm; padding: 28mm 24mm; position: relative; overflow: hidden; page-break-after: always; }}
.cover:after {{ content:""; position:absolute; width:90mm; height:90mm; border-radius:50%; right:-20mm; top:-15mm; background: radial-gradient(circle,rgba(245,166,35,.55),rgba(245,166,35,0) 68%); }}
.brand {{ font-size:10pt; letter-spacing:2px; color:#f5a623; }}
.cover h1 {{ font-size:30pt; line-height:1.25; margin:48mm 0 8mm; color:#fff; }}
.cover .sub {{ font-size:13pt; color:#d1d5db; line-height:1.7; }}
.cover .meta {{ position:absolute; bottom:22mm; left:24mm; right:24mm; font-size:9pt; color:#9ca3af; display:flex; justify-content:space-between; }}
.content {{ padding-top: 2mm; }}
h1 {{ font-size:18pt; color:#111827; border-bottom:2px solid #f5a623; padding-bottom:2mm; margin:8mm 0 4mm; break-after: avoid; }}
h2 {{ font-size:14pt; color:#111827; margin:7mm 0 3mm; padding-left:3mm; border-left:4px solid #f5a623; break-after: avoid; }}
h3 {{ font-size:11pt; color:#374151; margin:4mm 0 2mm; break-after: avoid; }}
p {{ margin: 2mm 0; }}
ul, ol {{ margin: 2mm 0 3mm 5mm; padding-left: 4mm; }}
li {{ margin: 1mm 0; }}
table {{ width:100%; border-collapse:collapse; margin:3mm 0 4mm; font-size:8.6pt; page-break-inside:avoid; }}
th {{ background:#111827; color:#fff; text-align:left; padding:2mm; font-weight:600; }}
td {{ border:1px solid #e5e7eb; padding:1.8mm; vertical-align:top; }}
tr:nth-child(even) td {{ background:#fafafa; }}
code {{ font-family: Consolas, "Cascadia Code", monospace; background:#f3f4f6; color:#b45309; padding:0.4mm 1mm; border-radius:2px; font-size:8.6pt; }}
pre {{ background:#0f172a; color:#e5e7eb; border-radius:3mm; padding:3mm; font-size:8.2pt; line-height:1.55; white-space:pre-wrap; page-break-inside:avoid; }}
pre code {{ background:transparent; color:inherit; padding:0; }}
blockquote {{ margin:3mm 0; padding:3mm 4mm; background:#fffbeb; border-left:4px solid #f5a623; color:#4b5563; }}
hr {{ border:none; border-top:1px solid #e5e7eb; margin:6mm 0; }}
.toc {{ background:#f9fafb; border:1px solid #e5e7eb; border-radius:3mm; padding:4mm 6mm; margin:0 0 6mm; font-size:9pt; }}
.toc ul {{ list-style:none; margin:0; padding-left:0; }}
.toc ul ul {{ padding-left:5mm; }}
.toc a {{ color:#374151; text-decoration:none; }}
.toc > ul > li {{ margin:1.5mm 0; font-weight:600; }}
.footer-note {{ color:#9ca3af; font-size:8pt; margin-top:6mm; }}
</style></head>
<body>
<div class="cover">
  <div class="brand">真香外卖 · AI Native 平台</div>
  <h1>多门店需求<br>变更说明 v1.1</h1>
  <div class="sub">取消定位 · 取消地图 · 取消距离<br>虚拟门店手动选择</div>
  <div class="meta"><span>v1.1 · 2026-12-08</span><span>替代 v1.0 定位/地图/距离章节</span></div>
</div>
<div class="content">
<div class="toc"><strong>目录</strong>{toc}</div>
{body}
<div class="footer-note">本文件为 v1.1 需求变更说明，和 v1.0 冲突时以本文件为准。</div>
</div>
</body></html>'''
out_html.write_text(html, encoding='utf-8')
print('wrote', out_html, len(html))
