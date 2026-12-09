import pymupdf

doc = pymupdf.open('preview.pdf')
for pno in [9, 10]:
    page = doc[pno]
    pix = page.get_pixmap(dpi=90)
    pix.save('shots/page%d.png' % (pno + 1))
    print('saved page%d' % (pno + 1))
