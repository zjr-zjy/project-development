import sys
from docx import Document
from docx.table import Table
from docx.text.paragraph import Paragraph

def iter_block_items(parent):
    from docx.oxml.ns import qn
    parent_elm = parent.element.body
    for child in parent_elm.iterchildren():
        if child.tag == qn('w:p'):
            yield Paragraph(child, parent)
        elif child.tag == qn('w:tbl'):
            yield Table(child, parent)

doc = Document(sys.argv[1])
for i, block in enumerate(iter_block_items(doc)):
    if isinstance(block, Paragraph):
        text = block.text.strip()
        if text:
            print(f"[P{i}] {text}")
    else:
        print(f"[T{i}] TABLE:")
        for r_idx, row in enumerate(block.rows):
            cells = [c.text.strip().replace('\n', ' | ') for c in row.cells]
            print(f"  ROW{r_idx}: {cells}")
