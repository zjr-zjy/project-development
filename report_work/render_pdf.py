import win32com.client
import os

src = r"c:\Users\祝暥\Desktop\11\report_work\网络安全技术实验报告1-文件加密实践（蒋兴宇 3248921104）.docx"
dst = r"c:\Users\祝暥\Desktop\11\report_work\preview.pdf"

word = win32com.client.Dispatch("Word.Application")
word.Visible = False
try:
    doc = word.Documents.Open(src, ReadOnly=True)
    doc.SaveAs2(dst, FileFormat=17)  # wdFormatPDF
    pages = doc.ComputeStatistics(2)  # wdStatisticPages
    doc.Close(False)
    print("pages:", pages)
finally:
    word.Quit()
print("pdf exists:", os.path.exists(dst))
