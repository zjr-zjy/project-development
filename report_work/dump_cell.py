from docx import Document

doc = Document('template.docx')
t = doc.tables[0]

def dump_cell(r, c, label):
    seen = set()
    for row in t.rows[r:r+2]:
        for cell in row.cells:
            if id(cell._tc) in seen:
                continue
            seen.add(id(cell._tc))
            if label in cell.text or len(cell.text.strip()) == 0:
                pass
    # 直接dump目标行
    cell = t.rows[r].cells[c]
    print('=== row%d cell%d ===' % (r, c))
    for pi, p in enumerate(cell.paragraphs):
        runs = [(r_.text, r_.font.name, r_.font.size) for r_ in p.runs]
        print('  p%d align=%s style=%s text=%r runs=%s' % (pi, p.alignment, p.style.name, p.text[:50], runs[:3]))

# row0: 学号+姓名
dump_cell(0, 5, 'x')
dump_cell(0, 7, 'x')
# row3: 实验目的、要求
dump_cell(3, 0, 'x')
# row5: 设计内容
dump_cell(5, 0, 'x')
# row7: 过程记录
dump_cell(7, 0, 'x')
# row9: 结果
dump_cell(9, 0, 'x')
# row11: 总结
dump_cell(11, 0, 'x')
