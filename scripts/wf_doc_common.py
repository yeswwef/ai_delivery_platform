# -*- coding: utf-8 -*-
"""Shared python-docx helpers for the Agent workflow upgrade documents."""
import re
from docx import Document
from docx.shared import Cm, Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_TAB_ALIGNMENT
from docx.enum.table import WD_TABLE_ALIGNMENT, WD_ALIGN_VERTICAL
from docx.oxml import OxmlElement
from docx.oxml.ns import qn

GREEN = "0F5132"
DARK_GREEN = "0B3B27"
DARK = "1F2D27"
GOLD = "C98A00"
GOLD_BRIGHT = "E7A200"
GRAY = "5E6B64"
LIGHT_GREEN = "EAF3EE"
LIGHT_GREEN_2 = "F4FAF6"
LIGHT_YELLOW = "FFF6DC"
LIGHT_BLUE = "EAF2FC"
LIGHT_RED = "FDECEC"
LIGHT_GRAY = "F3F5F4"
BORDER = "C9D7CE"
WHITE = "FFFFFF"
CN_FONT = "微软雅黑"
LATIN_FONT = "Calibri"
CODE_FONT = "Consolas"


def _ensure_rfonts(rpr, ascii_font=LATIN_FONT, eastasia_font=CN_FONT):
    rfonts = rpr.find(qn("w:rFonts"))
    if rfonts is None:
        rfonts = OxmlElement("w:rFonts")
        rpr.insert(0, rfonts)
    rfonts.set(qn("w:ascii"), ascii_font)
    rfonts.set(qn("w:hAnsi"), ascii_font)
    rfonts.set(qn("w:eastAsia"), eastasia_font)


def style_run(run, size=10.2, color=DARK, bold=False, italic=False, font=LATIN_FONT, eastasia=CN_FONT):
    run.font.name = font
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.italic = italic
    run.font.color.rgb = RGBColor.from_string(color)
    _ensure_rfonts(run._element.get_or_add_rPr(), font, eastasia)


def shade(cell, fill):
    tcPr = cell._tc.get_or_add_tcPr()
    old = tcPr.find(qn("w:shd"))
    if old is not None:
        tcPr.remove(old)
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), fill)
    tcPr.append(shd)


def set_cell_margins(cell, top=0.10, bottom=0.10, left=0.14, right=0.14):
    tcPr = cell._tc.get_or_add_tcPr()
    mar = tcPr.find(qn("w:tcMar"))
    if mar is None:
        mar = OxmlElement("w:tcMar")
        tcPr.append(mar)
    for name, val in (("top", top), ("bottom", bottom), ("start", left), ("end", right),
                      ("left", left), ("right", right)):
        node = mar.find(qn("w:" + name))
        if node is None:
            node = OxmlElement("w:" + name)
            mar.append(node)
        node.set(qn("w:w"), str(int(Cm(val).twips)))
        node.set(qn("w:type"), "dxa")


def set_table_borders(table, color=BORDER, sz=4):
    tblPr = table._tbl.tblPr
    old = tblPr.find(qn("w:tblBorders"))
    if old is not None:
        tblPr.remove(old)
    borders = OxmlElement("w:tblBorders")
    for edge in ("top", "left", "bottom", "right", "insideH", "insideV"):
        el = OxmlElement("w:" + edge)
        el.set(qn("w:val"), "single")
        el.set(qn("w:sz"), str(sz))
        el.set(qn("w:space"), "0")
        el.set(qn("w:color"), color)
        borders.append(el)
    tblPr.append(borders)


def set_table_fixed(table, widths_cm):
    table.autofit = False
    tblPr = table._tbl.tblPr
    layout = OxmlElement("w:tblLayout")
    layout.set(qn("w:type"), "fixed")
    tblPr.append(layout)
    total = sum(widths_cm)
    tblW = tblPr.find(qn("w:tblW"))
    if tblW is None:
        tblW = OxmlElement("w:tblW")
        tblPr.append(tblW)
    tblW.set(qn("w:type"), "dxa")
    tblW.set(qn("w:w"), str(int(Cm(total).twips)))
    for i, w in enumerate(widths_cm):
        if i < len(table.columns):
            table.columns[i].width = Cm(w)


def _set_repeat_header(row):
    trPr = row._tr.get_or_add_trPr()
    hdr = OxmlElement("w:tblHeader")
    trPr.append(hdr)


def _set_cant_split(row):
    trPr = row._tr.get_or_add_trPr()
    cs = OxmlElement("w:cantSplit")
    trPr.append(cs)


_INLINE = re.compile(r"(\*\*.+?\*\*|`[^`]+`)")


def add_inline(paragraph, text, size=10.2, color=DARK, bold=False, accent=DARK):
    pos = 0
    for m in _INLINE.finditer(text or ""):
        if m.start() > pos:
            r = paragraph.add_run(text[pos:m.start()])
            style_run(r, size=size, color=color, bold=bold)
        token = m.group(0)
        if token.startswith("**") and token.endswith("**") and len(token) >= 4:
            r = paragraph.add_run(token[2:-2])
            style_run(r, size=size, color=accent, bold=True)
        elif token.startswith("`") and token.endswith("`") and len(token) >= 2:
            r = paragraph.add_run(token[1:-1])
            style_run(r, size=max(8.0, size - 0.6), color="8A4B00", bold=False, font=CODE_FONT)
        pos = m.end()
    if pos < len(text or ""):
        r = paragraph.add_run(text[pos:])
        style_run(r, size=size, color=color, bold=bold)
    if not (text or "").strip():
        r = paragraph.add_run("")
        style_run(r, size=size, color=color, bold=bold)


def add_para(doc, text="", size=10.2, color=DARK, bold=False, align=None,
             space_before=0, space_after=4, line=1.35, left_indent=None,
             first_line_indent=None, keep_with_next=False):
    p = doc.add_paragraph()
    pf = p.paragraph_format
    pf.space_before = Pt(space_before)
    pf.space_after = Pt(space_after)
    pf.line_spacing = line
    if align is not None:
        p.alignment = align
    if left_indent is not None:
        pf.left_indent = Cm(left_indent)
    if first_line_indent is not None:
        pf.first_line_indent = Cm(first_line_indent)
    pf.keep_with_next = keep_with_next
    add_inline(p, text, size=size, color=color, bold=bold)
    return p


def add_bullet(doc, text, level=0, size=10.0, color=DARK, space_after=2):
    prefix = "•  " if level == 0 else "–  "
    left = 0.50 + level * 0.45
    p = doc.add_paragraph()
    pf = p.paragraph_format
    pf.left_indent = Cm(left + 0.32)
    pf.first_line_indent = Cm(-0.32)
    pf.space_before = Pt(0)
    pf.space_after = Pt(space_after)
    pf.line_spacing = 1.30
    r = p.add_run(prefix)
    style_run(r, size=size, color=GREEN, bold=True)
    add_inline(p, text, size=size, color=color)
    return p


def add_numbered(doc, idx, text, size=10.0, color=DARK, space_after=2, left=0.55):
    p = doc.add_paragraph()
    pf = p.paragraph_format
    pf.left_indent = Cm(left + 0.42)
    pf.first_line_indent = Cm(-0.42)
    pf.space_before = Pt(0)
    pf.space_after = Pt(space_after)
    pf.line_spacing = 1.30
    r = p.add_run(f"{idx}. ")
    style_run(r, size=size, color=GREEN, bold=True)
    add_inline(p, text, size=size, color=color)
    return p


def add_h1(doc, text):
    p = doc.add_paragraph(style="Heading 1")
    add_inline(p, text, size=16, color=GREEN, bold=True, accent=GREEN)
    pf = p.paragraph_format
    pf.space_before = Pt(14)
    pf.space_after = Pt(6)
    pf.keep_with_next = True
    pPr = p._p.get_or_add_pPr()
    pBdr = OxmlElement("w:pBdr")
    bottom = OxmlElement("w:bottom")
    bottom.set(qn("w:val"), "single")
    bottom.set(qn("w:sz"), "8")
    bottom.set(qn("w:space"), "3")
    bottom.set(qn("w:color"), GOLD_BRIGHT)
    pBdr.append(bottom)
    pPr.append(pBdr)
    return p


def add_h2(doc, text):
    p = doc.add_paragraph(style="Heading 2")
    add_inline(p, text, size=12.5, color=GREEN, bold=True, accent=GREEN)
    pf = p.paragraph_format
    pf.space_before = Pt(10)
    pf.space_after = Pt(3)
    pf.keep_with_next = True
    return p


def add_h3(doc, text):
    p = doc.add_paragraph(style="Heading 3")
    add_inline(p, text, size=10.8, color=DARK, bold=True, accent=GREEN)
    pf = p.paragraph_format
    pf.space_before = Pt(7)
    pf.space_after = Pt(2)
    pf.keep_with_next = True
    return p


def write_cell(cell, text, size=8.8, color=DARK, bold=False, align=None, accent=GREEN):
    lines = (text or "").split("\n")
    first = True
    for line in lines:
        p = cell.paragraphs[0] if first else cell.add_paragraph()
        first = False
        pf = p.paragraph_format
        pf.space_before = Pt(0)
        pf.space_after = Pt(1.5)
        pf.line_spacing = 1.12
        if align is not None:
            p.alignment = align
        add_inline(p, line, size=size, color=color, bold=bold, accent=accent)


def init_document(title=None):
    doc = Document()
    sec = doc.sections[0]
    sec.page_width = Cm(21.0)
    sec.page_height = Cm(29.7)
    sec.top_margin = Cm(1.9)
    sec.bottom_margin = Cm(1.7)
    sec.left_margin = Cm(2.0)
    sec.right_margin = Cm(2.0)
    sec.header_distance = Cm(0.9)
    sec.footer_distance = Cm(0.9)
    styles = doc.styles
    normal = styles["Normal"]
    normal.font.name = LATIN_FONT
    normal.font.size = Pt(10.2)
    normal.font.color.rgb = RGBColor.from_string(DARK)
    _ensure_rfonts(normal.element.get_or_add_rPr())
    normal.paragraph_format.space_after = Pt(3)
    normal.paragraph_format.line_spacing = 1.35
    for name, size, color, before, after in (
        ("Heading 1", 16, GREEN, 14, 6),
        ("Heading 2", 12.5, GREEN, 10, 3),
        ("Heading 3", 10.8, DARK, 7, 2),
    ):
        st = styles[name]
        st.font.name = LATIN_FONT
        st.font.size = Pt(size)
        st.font.bold = True
        st.font.color.rgb = RGBColor.from_string(color)
        _ensure_rfonts(st.element.get_or_add_rPr())
        st.paragraph_format.space_before = Pt(before)
        st.paragraph_format.space_after = Pt(after)
    return doc


def add_page_number_footer(doc, left_text, right_prefix="第 "):
    sec = doc.sections[0]
    sec.different_first_page_header_footer = True
    # header
    header = sec.header
    hp = header.paragraphs[0]
    hp.text = ""
    hp.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    r = hp.add_run(left_text)
    style_run(r, size=8.2, color=GRAY)
    # footer
    fp = sec.footer.paragraphs[0]
    fp.text = ""
    fp.paragraph_format.tab_stops.add_tab_stop(Cm(16.8), WD_TAB_ALIGNMENT.RIGHT)
    r1 = fp.add_run(left_text + "\t")
    style_run(r1, size=8.2, color=GRAY)
    r2 = fp.add_run(right_prefix)
    style_run(r2, size=8.2, color=GRAY)
    _add_field(fp, "PAGE")
    r3 = fp.add_run(" 页 / 共 ")
    style_run(r3, size=8.2, color=GRAY)
    _add_field(fp, "NUMPAGES")
    r4 = fp.add_run(" 页")
    style_run(r4, size=8.2, color=GRAY)


def _add_field(paragraph, field):
    def fld_char(t):
        r = paragraph.add_run()
        el = OxmlElement("w:fldChar")
        el.set(qn("w:fldCharType"), t)
        r._r.append(el)
        style_run(r, size=8.2, color=GRAY)
        return r
    fld_char("begin")
    r = paragraph.add_run()
    instrText = OxmlElement("w:instrText")
    instrText.set(qn("xml:space"), "preserve")
    instrText.text = f" {field} "
    r._r.append(instrText)
    style_run(r, size=8.2, color=GRAY)
    fld_char("separate")
    r = paragraph.add_run("1")
    style_run(r, size=8.2, color=GRAY)
    fld_char("end")


def add_cover(doc, eyebrow, title_lines, subtitle, meta_pairs, scope_text, footer_line):
    t = doc.add_table(rows=1, cols=1)
    set_table_fixed(t, [16.8])
    cell = t.rows[0].cells[0]
    shade(cell, DARK_GREEN)
    set_cell_margins(cell, top=0.7, bottom=0.55, left=0.75, right=0.75)
    p = cell.paragraphs[0]
    p.paragraph_format.space_after = Pt(14)
    r = p.add_run(eyebrow)
    style_run(r, size=9.5, color=GOLD_BRIGHT, bold=True)
    for i, line in enumerate(title_lines):
        p = cell.add_paragraph()
        p.paragraph_format.space_after = Pt(3)
        p.paragraph_format.line_spacing = 1.1
        r = p.add_run(line)
        style_run(r, size=26 if i == 0 else 23, color=WHITE, bold=True)
    p = cell.add_paragraph()
    p.paragraph_format.space_before = Pt(12)
    p.paragraph_format.space_after = Pt(10)
    r = p.add_run(subtitle)
    style_run(r, size=11.2, color="D9E8DD")
    p = cell.add_paragraph()
    p.paragraph_format.space_after = Pt(2)
    r = p.add_run(footer_line)
    style_run(r, size=8.8, color="B8CFBE")
    add_para(doc, "", space_after=5)
    mt = doc.add_table(rows=0, cols=2)
    set_table_fixed(mt, [4.2, 12.4])
    set_table_borders(mt)
    for k, v in meta_pairs:
        row = mt.add_row()
        _set_cant_split(row)
        c0, c1 = row.cells
        shade(c0, LIGHT_GREEN)
        set_cell_margins(c0); set_cell_margins(c1)
        write_cell(c0, "**" + k + "**", size=8.9, color=GREEN, accent=GREEN)
        write_cell(c1, v, size=8.9, color=DARK)
    add_para(doc, scope_text, size=9.3, color=GRAY, space_before=9, space_after=4, line=1.35)
    doc.add_page_break()


def add_callout(doc, title, lines, fill=LIGHT_GREEN, accent=GREEN, title_color=GREEN, size=9.4):
    t = doc.add_table(rows=1, cols=2)
    set_table_fixed(t, [0.18, 16.62])
    left, right = t.rows[0].cells
    shade(left, accent)
    shade(right, fill)
    set_cell_margins(left, top=0.0, bottom=0.0, left=0.0, right=0.0)
    set_cell_margins(right, top=0.14, bottom=0.12, left=0.22, right=0.22)
    # clear left cell empty
    left.paragraphs[0].text = ""
    first = True
    if title:
        p = right.paragraphs[0]
        p.paragraph_format.space_after = Pt(3)
        add_inline(p, "**" + title + "**", size=10.0, color=title_color, accent=title_color)
        first = False
    for line in lines:
        p = right.paragraphs[0] if first else right.add_paragraph()
        first = False
        p.paragraph_format.space_after = Pt(2)
        p.paragraph_format.line_spacing = 1.28
        add_inline(p, line, size=size, color=DARK, accent=GREEN)
    add_para(doc, "", space_after=3, size=2)
    return t


def add_table(doc, headers, rows, widths, header_fill=GREEN, header_color=WHITE,
              font_size=8.7, header_size=8.9, zebra=True):
    table = doc.add_table(rows=1, cols=len(headers))
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    set_table_fixed(table, widths)
    set_table_borders(table)
    hdr = table.rows[0]
    _set_repeat_header(hdr); _set_cant_split(hdr)
    for i, h in enumerate(headers):
        c = hdr.cells[i]
        shade(c, header_fill)
        set_cell_margins(c)
        c.vertical_alignment = WD_ALIGN_VERTICAL.CENTER
        write_cell(c, h, size=header_size, color=header_color, bold=True, accent=header_color)
    for ri, row_data in enumerate(rows):
        row = table.add_row()
        _set_cant_split(row)
        for ci, val in enumerate(row_data):
            c = row.cells[ci]
            if zebra and ri % 2 == 1:
                shade(c, LIGHT_GREEN_2)
            set_cell_margins(c)
            c.vertical_alignment = WD_ALIGN_VERTICAL.TOP
            write_cell(c, val, size=font_size, color=DARK, accent=GREEN)
    add_para(doc, "", space_after=3, size=2)
    return table


def add_code(doc, code):
    t = doc.add_table(rows=1, cols=1)
    set_table_fixed(t, [16.6])
    cell = t.rows[0].cells[0]
    shade(cell, LIGHT_GRAY)
    set_cell_margins(cell, top=0.16, bottom=0.14, left=0.20, right=0.20)
    first = True
    for line in code.split("\n"):
        p = cell.paragraphs[0] if first else cell.add_paragraph()
        first = False
        p.paragraph_format.space_before = Pt(0)
        p.paragraph_format.space_after = Pt(0)
        p.paragraph_format.line_spacing = 1.0
        r = p.add_run(line if line else " ")
        style_run(r, size=8.2, color="1F2D27", font=CODE_FONT)
    add_para(doc, "", space_after=3, size=2)
    return t


def add_image(doc, path, width_cm=16.4, caption=None):
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(3)
    p.paragraph_format.space_after = Pt(2)
    p.add_run().add_picture(str(path), width=Cm(width_cm))
    if caption:
        cp = add_para(doc, caption, size=8.7, color=GRAY, align=WD_ALIGN_PARAGRAPH.CENTER,
                      space_before=0, space_after=8, line=1.2)
        cp.runs and None
    return p


def add_toc_map(doc, items, widths=(2.4, 14.4)):
    """Manual reading map table: chapter -> what it explains."""
    add_table(doc, ["章节", "这一章讲什么 / 什么时候看"], [[a, b] for a, b in items], widths)


def save(doc, path):
    doc.save(str(path))
    return path
