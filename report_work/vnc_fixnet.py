import time
from vncdotool import api

c = api.connect("127.0.0.1::5901", password="123456")
c.timeout = 45

SHIFT_MAP = {
    "&": "shift-7", "|": "shift-backslash", '"': "shift-apostrophe",
    ":": "shift-semicolon", "*": "shift-8", ">": "shift-period",
    "<": "shift-comma", "(": "shift-9", ")": "shift-0",
    "$": "shift-4", "#": "shift-3", "!": "shift-1", "?": "shift-slash",
    "+": "shift-equal", "_": "shift-minus", "%": "shift-5",
    "@": "shift-2", "^": "shift-6", "~": "shift-grave",
    "'": "apostrophe",
}

def typetext(text, delay=0.1):
    for ch in text:
        key = SHIFT_MAP.get(ch, ch)
        if ch == " ":
            key = "space"
        elif ch.isupper():
            key = "shift-" + ch.lower()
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

    run("ip -br a", "shots/n1_ip.png", wait=2)
    run("ls /etc/netplan", "shots/n2_netplan.png", wait=2)
    run("cat /etc/netplan/50-cloud-init.yaml", "shots/n3_cat.png", wait=2)

    code = (
        "network:\\n"
        "  version: 2\\n"
        "  ethernets:\\n"
        "    allif:\\n"
        "      match:\\n"
        "        name: en*\\n"
        "      dhcp4: true\\n"
        "      dhcp6: false\\n"
    )
    run("sudo mkdir -p /etc/netplan", None, wait=2)
    run("sudo python3 -c \"open('/etc/netplan/99-dhcp.yaml','w').write('" + code + "')\"", None, wait=3)
    run("cat /etc/netplan/99-dhcp.yaml", "shots/n4_newyaml.png", wait=2)
    run("sudo netplan apply", None, wait=2)
    typetext("wlgc1234", 0.35)
    enter()
    time.sleep(18)
    shot("shots/n5_apply.png")
    run("ip -br a", "shots/n6_ip2.png", wait=2)
    run("ping -c 2 -W 3 192.168.131.1", "shots/n7_ping_gw.png", wait=10)
    run("ping -c 2 -W 3 mirrors.tuna.tsinghua.edu.cn", "shots/n8_ping_tuna.png", wait=10)
finally:
    try:
        c.disconnect()
    except Exception:
        pass
print("netfix done")
