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

try:
    typetext("echo wlgc1234 | sudo -S reboot")
    enter(8)
    print("reboot command sent")
finally:
    try:
        c.disconnect()
    except Exception:
        pass
