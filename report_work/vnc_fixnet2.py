import time
from vncdotool import api

c = api.connect("127.0.0.1::5901", password="123456")
c.timeout = 45

SHIFTED = set('&|":*><()$#!?+%@^~')

def typetext(text, delay=0.1):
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

def enter():
    time.sleep(0.5)
    c.keyPress("enter")

def shot(path):
    try:
        c.captureScreen(path)
        print("shot:", path)
    except Exception as e:
        print("shot failed:", path, e)

def run(cmd, path=None, wait=3):
    typetext(cmd)
    enter()
    time.sleep(wait)
    if path:
        shot(path)

try:
    time.sleep(1)
    c.keyPress("ctrl-alt-t")
    time.sleep(5)

    # sudo credential cache
    run("sudo -v", None, wait=3)
    typetext("wlgc1234", 0.35)
    enter()
    time.sleep(3)
    shot("shots/f1_sudo.png")

    # remove NM static netplan files, write dhcp config
    run("sudo rm -f /etc/netplan/90-NM-*.yaml", None, wait=2)
    yamllines = (
        "network:\\n"
        "  version: 2\\n"
        "  ethernets:\\n"
        "    ens33:\\n"
        "      dhcp4: true\\n"
        "      dhcp6: false\\n"
    )
    run("sudo python3 -c \"open('/etc/netplan/99-dhcp.yaml','w').write('" + yamllines + "')\"", None, wait=3)
    run("cat /etc/netplan/99-dhcp.yaml", "shots/f2_yaml.png", wait=2)
    run("ls /etc/netplan", "shots/f3_ls.png", wait=2)

    # apply and verify
    run("sudo netplan apply", None, wait=20)
    run("ip -br a", "shots/f4_ip.png", wait=2)
    run("ping -c 2 -W 3 192.168.131.1", "shots/f5_ping_gw.png", wait=8)
    run("ping -c 2 -W 3 mirrors.tuna.tsinghua.edu.cn", "shots/f6_ping_tuna.png", wait=8)

    # switch apt mirror to tuna and update
    run("sudo sed -i 's|http://cn.archive.ubuntu.com/ubuntu|https://mirrors.tuna.tsinghua.edu.cn/ubuntu|g; s|http://archive.ubuntu.com/ubuntu|https://mirrors.tuna.tsinghua.edu.cn/ubuntu|g; s|http://security.ubuntu.com/ubuntu|https://mirrors.tuna.tsinghua.edu.cn/ubuntu|g' /etc/apt/sources.list.d/ubuntu.sources", "shots/f7_sed.png", wait=4)
    run("sudo apt update", "shots/f8_update.png", wait=90)

    # install everything
    run("sudo apt install -y openssh-server open-vm-tools open-vm-tools-desktop john rar xdotool scrot", None, wait=240)
    shot("shots/f9_install.png")
    time.sleep(120)
    shot("shots/f10_install2.png")
finally:
    try:
        c.disconnect()
    except Exception:
        pass
print("fixnet2 done")
