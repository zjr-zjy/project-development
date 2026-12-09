import re
xml = open('unpacked/word/document.xml', encoding='utf-8').read()
i = xml.find('【实验目的】')
seg = xml[max(0, i - 1500):i + 100]
m = re.findall(r'<w:rPr>.*?</w:rPr>', seg, re.S)
if m:
    print(m[-1][:700])
szs = re.findall(r'<w:sz w:val="(\d+)"', seg)
print('sizes:', szs[-4:])
fonts = re.findall(r'w:eastAsia="([^"]+)"', seg)
print('eastAsia fonts:', fonts[-4:])
