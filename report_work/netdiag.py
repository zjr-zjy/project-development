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
    typetext("ss -tln | head -5")
    enter(3)
    typetext("ping -c 2 -W 2 223.5.5.5")
    enter(6)
    shot("shots/netdiag1.png")
    typetext("curl -m 5 -sI http://223.5.5.5 | head -1; echo TCP-RC=$?")
    enter(8)
    shot("shots/netdiag2.png")
finally:
    try:
        c.disconnect()
    except Exception:
        pass
print("netdiag done")
