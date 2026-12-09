import time
from vncdotool import api

c = api.connect("127.0.0.1::5901", password="123456")
c.timeout = 30

SHIFTED = set('&|":*><()$#!?+%@^~')

def typetext(text, delay=0.12):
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

def enter(wait=3):
    time.sleep(0.5)
    c.keyPress("enter")
    time.sleep(wait)

def shot(path):
    try:
        c.refreshScreen()
        time.sleep(0.6)
        c.captureScreen(path)
        print("shot:", path)
    except Exception as e:
        print("shot failed:", e)

try:
    typetext("systemctl status ssh --no-pager | head -6")
    enter(4)
    shot("shots/sshstatus1.png")
    typetext("echo wlgc1234 | sudo -S systemctl enable --now ssh")
    enter(5)
    shot("shots/sshstatus2.png")
    typetext("ss -tln | grep :22")
    enter(3)
    shot("shots/sshstatus3.png")
finally:
    try:
        c.disconnect()
    except Exception:
        pass
print("fixssh2 done")
