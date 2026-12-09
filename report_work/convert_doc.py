import win32com.client
import os

src = r"c:\Users\祝暥\Desktop\11\report_work\加解密对抗练习.doc"
dst = r"c:\Users\祝暥\Desktop\11\report_work\加解密对抗练习.docx"
txt = r"c:\Users\祝暥\Desktop\11\report_work\加解密对抗练习.txt"

word = win32com.client.Dispatch("Word.Application")
word.Visible = False
try:
    doc = word.Documents.Open(src, ReadOnly=True)
    doc.SaveAs2(dst, FileFormat=16)  # wdFormatDocumentDefault = docx
    doc.SaveAs2(txt, FileFormat=2)   # wdFormatText
    doc.Close(False)
finally:
    word.Quit()
print("done", os.path.exists(dst), os.path.exists(txt))
