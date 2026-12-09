import time
from vncdotool import api

c = api.connect("127.0.0.1::5901", password="123456")
c.timeout = 45

SHIFTED = set('&|":*><()$#!?+%@^~')

def typetext(text, delay=0.08):
    for ch in text:
        if ch == " ":
            key = "space"
        elif ch == "\\":
            key = "bslash"
        elif ch in SHIFTED:
            key = "shift-" + ch
        elif ch.isupper():
            key = "shift-" + ch.lower()
        else:
            key = ch
        try:
            c.keyPress(key)
        except Exception as e:
            print("keyPress error:", repr(ch), e)
            break
        time.sleep(delay)

def enter(wait=1.5):
    time.sleep(0.5)
    c.keyPress("enter")
    time.sleep(wait)

def shot(path):
    try:
        c.captureScreen(path)
        print("shot:", path)
    except Exception as e:
        print("shot failed:", path, e)

def run(cmd, path=None, wait=2.5):
    typetext(cmd)
    enter(wait)
    if path:
        shot(path)

try:
    time.sleep(2)
    c.keyPress("ctrl-alt-t")
    time.sleep(6)

    # 放大终端字体便于截图阅读
    for _ in range(3):
        c.keyPress("ctrl-shift-=")
        time.sleep(0.8)

    run("cd ~/exp", None, 1.5)
    run("uname -a", "shots/r1_s00_env.png", 2)
    run("cat secret.txt", "shots/r1_s01_file.png", 2)

    # ===== 第一轮：3位纯数字口令 =====
    run("rar a -p739 secret1.rar secret.txt", "shots/r1_s02_enc.png", 3)
    run("rar l secret1.rar", "shots/r1_s03_list.png", 2)
    run("export PATH=$HOME/john-1.9.0-jumbo-1/run:$PATH", None, 1.5)
    run("rar2john secret1.rar > s1.hash && cat s1.hash", "shots/r1_s04_hash.png", 3)
    run("john --mask=?d?d?d s1.hash", "shots/r1_s05_crack.png", 16)
    shot("shots/r1_s05b_crack2.png")
    run("rar x -p739 secret1.rar /tmp/r1/", None, 3)
    run("cat /tmp/r1/secret.txt | head -3", "shots/r1_s06_verify.png", 2)

    # ===== 第二轮：4位小写字母口令（字典破解） =====
    run("rar a -plove secret2.rar secret.txt", "shots/r2_s01_enc.png", 3)
    run("rar2john secret2.rar > s2.hash", None, 2)
    run("john --wordlist=/usr/share/john/password.lst s2.hash", "shots/r2_s02_crack.png", 25)
    shot("shots/r2_s02b_crack2.png")
    run("rar x -plove secret2.rar /tmp/r2/", None, 3)
    run("cat /tmp/r2/secret.txt | head -3", "shots/r2_s03_verify.png", 2)
finally:
    try:
        c.disconnect()
    except Exception:
        pass
print("session1 done")
