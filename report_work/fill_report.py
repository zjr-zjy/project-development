# -*- coding: utf-8 -*-
"""填写模板中的实验报告1（文件加密实践 = 加解密对抗实验）"""
import copy
from docx import Document
from docx.shared import Cm, Pt
from docx.oxml.ns import qn
from docx.enum.text import WD_ALIGN_PARAGRAPH

SRC = 'template.docx'
DST = '网络安全技术实验报告1-文件加密实践（蒋兴宇 3248921104）.docx'
IMG = 'shots/'

doc = Document(SRC)
t = doc.tables[0]

def songti(run):
    run.font.name = '宋体'
    r = run._element.rPr
    if r is None:
        run._element.get_or_add_rPr()
    rPr = run._element.rPr
    rFonts = rPr.find(qn('w:rFonts'))
    if rFonts is None:
        from docx.oxml import OxmlElement
        rFonts = OxmlElement('w:rFonts')
        rPr.append(rFonts)
    rFonts.set(qn('w:ascii'), '宋体')
    rFonts.set(qn('w:hAnsi'), '宋体')
    rFonts.set(qn('w:eastAsia'), '宋体')

def clear_cell(cell):
    for p in list(cell.paragraphs):
        p._p.getparent().remove(p._p)
    # 清掉非段落子节点中的文本框等（保留tcPr）
    for child in list(cell._tc):
        if child.tag != qn('w:tcPr') and child.tag != qn('w:p'):
            cell._tc.remove(child)

def para(cell, text, bold=False, center=False, size=None, space_after=4):
    p = cell.add_paragraph()
    if center:
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_after = Pt(space_after)
    run = p.add_run(text)
    songti(run)
    run.bold = bold
    if size:
        run.font.size = Pt(size)
    return p

def img_para(cell, img, caption, width_cm=14.0):
    p = cell.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_after = Pt(0)
    run = p.add_run()
    run.add_picture(IMG + img, width=Cm(width_cm))
    cap = cell.add_paragraph()
    cap.alignment = WD_ALIGN_PARAGRAPH.CENTER
    cap.paragraph_format.space_after = Pt(6)
    r2 = cap.add_run(caption)
    songti(r2)
    r2.font.size = Pt(9)
    return p

# ---------- row0: 学号、姓名 ----------
def fill_plain(cell, text):
    p = cell.paragraphs[0]
    run = p.add_run(text)
    songti(run)

fill_plain(t.rows[0].cells[5], '3248921104')
fill_plain(t.rows[0].cells[7], '蒋兴宇')

# ---------- row3: 实验目的、要求 ----------
cell = t.rows[3].cells[0]
clear_cell(cell)
para(cell, '【实验目的】')
para(cell, '1．掌握口令的生成原则，切身体会口令复杂性对系统安全的影响；')
para(cell, '2．掌握用压缩工具对文件进行口令加密的方法；')
para(cell, '3．了解口令破解工具 John the Ripper 的使用，认识暴力穷举、字典攻击、掩码攻击三种常见破解方式；')
para(cell, '4．通过加密与破解的对抗练习，学会分析口令生成策略的得当与否，养成设置高强度口令的习惯。')
para(cell, '【实验内容】')
para(cell, '两人一组进行对抗：一方按某种策略生成3～6位口令并用rar对口令加密文件，共进行四次；另一方使用破解工具破解这些加密文件，四个回合总时间短的一方获胜。完成后交换角色，记录每一回合的口令、生成策略和破解时间。')
para(cell, '【实验原理和方法】')
para(cell, 'rar压缩包使用AES算法加密数据，加密密钥由用户口令经PBKDF2-SHA256运算派生（本实验中迭代次数为32768次），破解时无法绕过口令直接解密，只能逐个尝试候选口令。John the Ripper先用rar2john把加密压缩包转换成哈希串，再按掩码（mask）、字典（wordlist）等方式枚举候选口令逐个验证。口令每增加一位、字符集每扩大一类，候选总数成倍增长，这正是口令复杂性的意义。')
para(cell, '指导书推荐的WinRAR与ARPR运行于Windows平台，考虑到破解软件不宜安装在物理机上，本实验改在VMware虚拟机（Ubuntu 24.04）中用命令行工具rar 7.00与John the Ripper 1.9.0-Jumbo-1完成，加密与破解原理相同。')

# ---------- row5: 实验设计内容 ----------
cell = t.rows[5].cells[0]
clear_cell(cell)
para(cell, '1．实验环境：VMware Workstation 17虚拟机，Ubuntu 24.04.4 LTS（2核CPU、6GB内存）；加密工具rar 7.00（命令行版），破解工具John the Ripper 1.9.0-Jumbo-1（openwall源码自行编译）。')
para(cell, '2．测试材料：在用户主目录下建立exp目录，放入"机密"文件secret.txt（内容含班级、姓名、学号及一句验证用英文）。')
para(cell, '3．四轮口令设计（长度覆盖3～6位）：')
para(cell, '第一轮：3位纯数字"739"，策略是短数字、方便输入记忆；')
para(cell, '第二轮：4位小写字母"love"，策略是取常见英文单词；')
para(cell, '第三轮：5位数字"20418"，策略是生日日期（2004年1月8日）的缩写；')
para(cell, '第四轮：6位字母+数字"jxy104"，策略是姓名拼音缩写加学号后3位。')
para(cell, '4．破解方式设计：第一、三轮分别用纯数字掩码?d?d?d和?d?d?d?d?d穷举；第二轮用John自带的password.lst字典（3558条常见弱口令）进行字典攻击；第四轮先估算全字符集穷举的工作量，再根据口令规律改用掩码jxy?d?d?d。')
para(cell, '5．每轮流程：rar加密生成压缩包→rar2john提取哈希→john按选定方式破解→用破解出的口令解压验证文件内容，记录破解时间。')

# ---------- row7: 过程记录 ----------
cell = t.rows[7].cells[0]
clear_cell(cell)
para(cell, '（1）实验准备：进入虚拟机，查看系统信息，准备好作为"机密"材料的secret.txt，其内容如下。')
img_para(cell, 'r1_s00_env.png', '图1  实验环境（Ubuntu 24.04虚拟机）')
img_para(cell, 'r1_s01_file.png', '图2  待加密的"机密"文件secret.txt内容')
para(cell, '（2）第一轮加密：以3位纯数字口令"739"将secret.txt加密为secret1.rar（rar a -p739），并列出压缩包确认。')
img_para(cell, 'r1_s02_enc.png', '图3  第一轮：用口令739加密生成secret1.rar')
para(cell, '（3）第一轮破解：先用rar2john提取压缩包哈希，再用john以掩码?d?d?d对全部1000个3位数字组合进行穷举，约2秒即破解出正确口令739。')
img_para(cell, 'r1_s04_hash.png', '图4  rar2john提取secret1.rar的哈希串')
img_para(cell, 'r1_s05_crack.png', '图5  第一轮：掩码穷举2秒破解出口令739')
para(cell, '（4）第一轮验证：用破解出的口令739解压到/tmp/r1，文件内容完整恢复，说明口令正确。')
img_para(cell, 'r1_s06_verify.png', '图6  用口令739解压验证')
para(cell, '（5）第二轮加密：以4位小写字母口令"love"加密生成secret2.rar。若用小写字母全穷举，4位共有26^4≈45.7万个组合，按实测约188个/秒需要40多分钟；因此破解方改用字典攻击。')
img_para(cell, 'r2_s01_enc.png', '图7  第二轮：用口令love加密生成secret2.rar')
para(cell, '（6）第二轮破解：使用John自带的password.lst字典（3558条常用弱口令）进行字典攻击，"love"这类常见单词在字典中，加载后不到1秒即破解成功。')
img_para(cell, 'r2_s02_crack.png', '图8  第二轮：字典攻击不到1秒破解出口令love')
para(cell, '（7）第二轮验证：用口令love解压，文件内容完整。')
img_para(cell, 'r2_s03_verify.png', '图9  用口令love解压验证')
para(cell, '（8）第三轮加密与破解：以5位数字口令"20418"加密生成secret3.rar。破解方用掩码?d?d?d?d?d穷举全部10万个5位数字组合，实测速度约188个/秒，共耗时约4分半钟破解成功。下面两图为破解进行中的状态（可以看到进度百分比、预估完成时间与速度）和破解完成时的输出。')
img_para(cell, 'r3_s01_enc.png', '图10  第三轮：用口令20418加密生成secret3.rar')
img_para(cell, 'r3_s02_progress.png', '图11  第三轮：掩码穷举进行中（5.08%，188个/秒）')
img_para(cell, 'r3_s03_done.png', '图12  第三轮：穷举4分多钟后破解出口令20418')
para(cell, '（9）第三轮验证：用口令20418解压，文件内容完整。')
img_para(cell, 'r3_s04_verify.png', '图13  用口令20418解压验证')
para(cell, '（10）第四轮加密与破解：以6位字母+数字口令"jxy104"加密生成secret4.rar。该口令若按"小写字母+数字"全字符集穷举，组合数为36^6≈21.8亿，按实测速度需要约130天，实际上不可行；破解方注意到口令很可能是"姓名拼音缩写+3位数字"的结构，改用掩码jxy?d?d?d，只需尝试1000个组合，2秒左右即破解成功。')
img_para(cell, 'r4_s01_enc.png', '图14  第四轮：用口令jxy104加密生成secret4.rar')
img_para(cell, 'r4_s02_crack.png', '图15  第四轮：掩码jxy?d?d?d破解出口令jxy104')
para(cell, '（11）第四轮验证及四轮结果汇总：用口令jxy104解压验证成功，并用john --show列出四轮破解出的全部口令。')
img_para(cell, 'r4_s03_verify.png', '图16  用口令jxy104解压验证')
img_para(cell, 'r4_s04_summary.png', '图17  john --show汇总四轮破解结果')

# ---------- row9: 实验结果记录 ----------
cell = t.rows[9].cells[0]
clear_cell(cell)
para(cell, '四轮加解密对抗的结果记录如下：')
tbl = cell.add_table(rows=5, cols=7)
try:
    tbl.style = 'Table Grid'
except Exception:
    pass
head = ['轮次', '口令', '长度/字符集', '生成策略', '破解方式', '候选数', '破解用时']
rows_data = [
    ['1', '739', '3位纯数字', '短数字好记', '掩码穷举?d?d?d', '1千', '约2秒'],
    ['2', 'love', '4位小写字母', '常见单词', '字典攻击(password.lst)', '3558条', '不到1秒'],
    ['3', '20418', '5位纯数字', '生日日期缩写', '掩码穷举?d?d?d?d?d', '10万', '约4分半钟'],
    ['4', 'jxy104', '6位字母+数字', '姓名缩写+学号后3位', '掩码攻击jxy?d?d?d', '1千', '约2秒'],
]
for ci, h in enumerate(head):
    run = tbl.rows[0].cells[ci].paragraphs[0].add_run(h)
    songti(run)
    run.bold = True
    run.font.size = Pt(9)
for ri, row in enumerate(rows_data, start=1):
    for ci, v in enumerate(row):
        run = tbl.rows[ri].cells[ci].paragraphs[0].add_run(v)
        songti(run)
        run.font.size = Pt(9)
para(cell, '')
para(cell, '与预期结果的比较和分析：')
para(cell, '1．口令长度与穷举时间的关系与理论预期一致：字符集不变时长度每加一位，候选总数扩大约10倍，3位数字2秒即可穷举完，5位数字就需要4分多钟；若到6位纯数字则要近1小时。')
para(cell, '2．第二轮说明口令再长，只要内容是常见单词，字典攻击照样秒破。"love"虽然4位，但位于3558条的弱口令字典中，比3位随机数字还不如。')
para(cell, '3．第四轮最能说明问题：按全字符集穷举21.8亿个组合需要上百天，理论上不可破解；但口令如果带有个人规律（姓名缩写、学号、生日），被熟人用掩码攻击缩小范围后只需一千个候选。可见"规律"比"长度"更致命。')
para(cell, '4．综合四轮来看，我作为加密方使用的四种口令生成策略（短数字、常见单词、生日、姓名缩写+学号）全部属于"策略不当"，都在很短时间内被破解，验证了指导书中口令生成原则的必要性：口令应当足够长（8位以上）、混用大小写字母/数字/符号、不使用个人信息和字典词，并且定期更换。')

# ---------- row11: 总结以及心得体会 ----------
cell = t.rows[11].cells[0]
clear_cell(cell)
para(cell, '通过这次加解密对抗实验，我第一次完整地站在"攻"和"防"两个角度看口令安全。加密时觉得"739""love"这样的口令又短又好记，应该很难被猜到；但轮到自己破解时才发现，工具 + 合适的策略可以把看似"私密"的口令在几秒到几分钟内还原出来，尤其是生日、姓名缩写这类和自己相关的数字字母组合，几乎没有防御力。')
para(cell, '实验也让我体会到破解速度和口令复杂性的量化关系：RAR5采用PBKDF2-SHA256（32768次迭代）刻意放慢了每次尝试的速度，即便如此，短口令还是扛不住穷举。口令安全的本质不是"藏好文件"，而是让候选空间大到工具穷举不完、让规律少到猜不中。以后设置口令时，我会使用长度8位以上、无个人信息的随机组合，并对不同账户使用不同口令。')
para(cell, '另外，本次实验把破解工具全部放在虚拟机的Linux环境里运行，未在物理机上安装来路不明的破解软件，也避免了实验对宿主机的安全影响，这是良好的安全习惯。')

doc.save(DST)
print('saved:', DST)
