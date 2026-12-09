from docx import Document
from docx.table import Table
from docx.oxml.ns import qn

doc = Document('网络安全技术实验报告1-文件加密实践（蒋兴宇 3248921104）.docx')
t = doc.tables[0]

print('row0 学号/姓名:', t.rows[0].cells[5].text, '/', t.rows[0].cells[7].text)
for r, name in [(3, '目的要求'), (5, '设计内容'), (7, '过程记录'), (9, '结果记录'), (11, '总结')]:
    cell = t.rows[r].cells[0]
    paras = len(cell.paragraphs)
    imgs = len(cell._tc.findall('.//' + qn('a:blip')))
    text = ' '.join(p.text for p in cell.paragraphs if p.text.strip())[:60]
    print('row%d(%s): paragraphs=%d images=%d | %s' % (r, name, paras, imgs, text))

for ti in range(1, 6):
    tt = doc.tables[ti]
    print('table%d row1: %s' % (ti, tt.rows[1].cells[1].text[:24]))
