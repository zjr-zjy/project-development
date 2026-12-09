import time
from vncdotool import api

c = api.connect("127.0.0.1::5901", password="123456")
c.timeout = 45

def typetext(text, delay=0.1):
    for ch in text:
        key = "space" if ch == " " else ch
        try:
            c.keyPress(key)
        except Exception as e:
            print("keyPress error:", e)
            break
        time.sleep(delay)

def enter():
    time.sleep(0.5)
    c.keyPress("enter")

def shot(path):
    try:
        c.captureScreen(path)
        print("shot:", path)
    except Exception as e:
        print("shot failed:", path, e)

def paste(text, path, wait=8):
    try:
        c.clientCutText(text)
        time.sleep(1)
        c.keyPress("ctrl-shift-v")
        time.sleep(1)
        shot(path + "_typed.png")
        enter()
        time.sleep(wait)
        shot(path + "_run.png")
    except Exception as e:
        print("paste failed:", e)

try:
    time.sleep(1)
    c.keyPress("ctrl-alt-t")
    time.sleep(5)
    shot("shots/d1_term.png")

    typetext("ping -c 2 192.168.131.1")
    enter()
    time.sleep(8)
    shot("shots/d2_ping_host.png")

    typetext("ping -c 2 202.101.172.35")
    enter()
    time.sleep(8)
    shot("shots/d3_ping_net.png")

    paste("echo PASTEWORKS", "shots/d4_paste", wait=3)

    paste("wget -T 6 -q -O /tmp/t.html http://mirrors.tuna.tsinghua.edu.cn/ ; echo RC-RESULT-WAIT", "shots/d5_wget", wait=12)
finally:
    try:
        c.disconnect()
    except Exception:
        pass
print("diag done")
