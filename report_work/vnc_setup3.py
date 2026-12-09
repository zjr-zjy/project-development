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

try:
    time.sleep(1)
    c.keyPress("ctrl-alt-t")
    time.sleep(5)
    shot("shots/s1_term.png")

    # 1. network test
    typetext("wget -q --spider http://mirrors.tuna.tsinghua.edu.cn/ubuntu/ && echo NET-OK || echo NET-FAIL")
    enter()
    time.sleep(10)
    shot("shots/s2_net.png")

    # 2. switch apt mirror to tuna (ubuntu 24.04 deb822 format)
    typetext("sudo sed -i 's|http://cn.archive.ubuntu.com/ubuntu|https://mirrors.tuna.tsinghua.edu.cn/ubuntu|g; s|http://archive.ubuntu.com/ubuntu|https://mirrors.tuna.tsinghua.edu.cn/ubuntu|g; s|http://security.ubuntu.com/ubuntu|https://mirrors.tuna.tsinghua.edu.cn/ubuntu|g' /etc/apt/sources.list.d/ubuntu.sources")
    enter()
    time.sleep(3)
    typetext("wlgc1234", 0.35)
    time.sleep(0.8)
    enter()
    time.sleep(2)
    shot("shots/s3_sed.png")

    # 3. apt update + install everything needed
    typetext("sudo apt update && sudo apt install -y openssh-server open-vm-tools open-vm-tools-desktop john rar xdotool scrot python3-pip")
    enter()
    time.sleep(3)
    shot("shots/s4_apt_start.png")
    time.sleep(120)
    shot("shots/s5_apt_mid.png")
    time.sleep(120)
    shot("shots/s6_apt_end.png")
finally:
    try:
        c.disconnect()
    except Exception:
        pass
print("session done")
