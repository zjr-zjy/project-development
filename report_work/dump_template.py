import sys
from docx import Document
from docx.table import Table
from docx.text.paragraph import Paragraph
from docx.oxml.ns import qn

doc = Document('template.docx')

def iter_blocks(doc):
    body = doc.element.body
    for child in body.iterchildren():
        if child.tag == qn('w:p'):
            yield Paragraph(child, doc)
        elif child.tag == qn('w:tbl'):
            yield Table(child, doc)

ti = 0
pi = 0
for block in iter_blocks(doc):
    if isinstance(block, Paragraph):
        t = block.text.strip()
        if t:
            print('P%d[%s]: %s' % (pi, block.style.name, t[:60]))
        pi += 1
    else:
        print('TABLE %d: %d rows x %d cols' % (ti, len(block.rows), len(block.columns)))
        for ri, row in enumerate(block.rows):
            cells = []
            seen = set()
            for c in row.cells:
                key = c._tc
                if id(key) in seen:
                    continue
                seen.add(id(key))
                cells.append(c.text.strip().replace('\n', '/')[:40])
            print('  row%d: %s' % (ri, ' || '.join(cells)))
        ti += 1
