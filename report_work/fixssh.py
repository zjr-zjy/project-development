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

def enter(wait=2.5):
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
    time.sleep(1)
    c.keyPress("ctrl-alt-t")
    time.sleep(6)
    typetext("sudo systemctl restart ssh")
    enter(3)
    typetext("wlgc1234", 0.35)
    enter(3)
    shot("shots/fixssh1.png")
    typetext("sudo ufw status")
    enter(3)
    shot("shots/fixssh2.png")
finally:
    try:
        c.disconnect()
    except Exception:
        pass
print("fixssh done")
