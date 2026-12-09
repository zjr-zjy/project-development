import time
from vncdotool import api

c = api.connect("127.0.0.1::5901", password="123456")
c.timeout = 45

def typetext(text, delay=0.12):
    for ch in text:
        key = "space" if ch == " " else ch
        try:
            c.keyPress(key)
        except Exception as e:
            print("keyPress error:", e)
            break
        time.sleep(delay)

try:
    time.sleep(1)
    c.keyPress("ctrl-alt-t")
    time.sleep(5)
    c.captureScreen("shots/term_check.png")
    typetext("sudo apt install -y openssh-server open-vm-tools open-vm-tools-desktop", 0.1)
    time.sleep(0.6)
    c.keyPress("enter")
    print("command sent")
    time.sleep(4)
    typetext("wlgc1234", 0.35)
    time.sleep(0.8)
    c.keyPress("enter")
    print("password sent")
finally:
    try:
        c.disconnect()
    except Exception:
        pass
print("session done")
