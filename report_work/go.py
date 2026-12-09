import sys
import time
import shlex
import subprocess
from vncdotool import api

VMX = r"D:\AppData\vm\Ubuntu 64 位\Ubuntu 64 位.vmx"
VMRUN = r"D:\XUNI\vmrun.exe"
SERVER = "127.0.0.1::5901"
USER, PASSWORD = "jxy", "wlgc1234"

def vmrun(args, timeout=120):
    cmd = [VMRUN, "-gu", USER, "-gp", PASSWORD] + args
    r = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
    if r.returncode != 0:
        print("vmrun rc=%d: %s%s" % (r.returncode, r.stdout[:100], r.stderr[:100]))
    return r.returncode == 0

def vmrun_out(script, timeout=120):
    # 执行脚本并把结果写到 /tmp/_out.txt，再拷回宿主机读取
    ok = vmrun(["runScriptInGuest", VMX, "/bin/bash", script + " > /tmp/_out.txt 2>&1"], timeout)
    if not ok:
        return ""
    vmrun(["copyFileFromGuestToHost", VMX, "/tmp/_out.txt", r"c:\Users\祝暥\Desktop\11\report_work\_out.txt"])
    import io
    with io.open(r"c:\Users\祝暥\Desktop\11\report_work\_out.txt", "r", encoding="utf-8", errors="replace") as f:
        return f.read()

def tmux_send(text, wait=2.0):
    script = "tmux send-keys -t demo -l -- " + shlex.quote(text) + "; tmux send-keys -t demo Enter"
    vmrun(["runScriptInGuest", VMX, "/bin/bash", script])
    time.sleep(wait)

def tmux_pane():
    return vmrun_out("tmux capture-pane -t demo -p")

_vnc = None

def vnc_connect():
    global _vnc
    _vnc = api.connect(SERVER, password="123456")
    _vnc.timeout = 25

def vnc_close():
    global _vnc
    if _vnc is not None:
        try:
            _vnc.disconnect()
        except Exception:
            pass
        _vnc = None

def typetext(text, delay=0.13):
    SHIFTED = set('&|":*><()$#!?+%@^~')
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
            _vnc.keyPress(key)
        except Exception as e:
            print("keyPress error:", repr(ch), e)
            break
        time.sleep(delay)

def attach_terminal():
    vmrun(["runScriptInGuest", VMX, "/bin/bash", "pkill -f gnome-terminal-server; sleep 1"])
    time.sleep(2)
    _vnc.keyPress("ctrl-alt-t")
    time.sleep(6)
    for _ in range(3):
        _vnc.keyPress("ctrl-shift-=")
        time.sleep(0.8)
    typetext("tmux a -t demo")
    time.sleep(0.5)
    _vnc.keyPress("enter")
    time.sleep(3)
    print("attached")

def micro_shot(path, attempts=4):
    for i in range(attempts):
        c = None
        try:
            c = api.connect(SERVER, password="123456")
            c.timeout = 20
            time.sleep(0.8)
            c.refreshScreen()
            time.sleep(1.0)
            c.captureScreen(path)
            try:
                c.disconnect()
            except Exception:
                pass
            print("shot ok:", path)
            return True
        except Exception as e:
            print("attempt %d failed: %s" % (i + 1, str(e)[:50]))
            if c is not None:
                try:
                    c.disconnect()
                except Exception:
                    pass
            time.sleep(2)
    print("shot FAILED:", path)
    return False

if __name__ == "__main__":
    stage = sys.argv[1]
    ok = True
    try:
        if stage == "attach":
            vnc_connect()
            attach_terminal()
        elif stage == "r1b":
            tmux_send("./john --mask=?d?d?d ~/exp/s1.hash", 15)
            ok = micro_shot("shots/r1_s05_crack.png")
            if ok:
                tmux_send("rar x -p739 ~/exp/secret1.rar /tmp/r1/", 4)
                tmux_send("cat /tmp/r1/secret.txt | head -3", 2)
                ok = micro_shot("shots/r1_s06_verify.png")
        elif stage == "r2":
            tmux_send("rar a -plove secret2.rar secret.txt", 4)
            ok = micro_shot("shots/r2_s01_enc.png")
            if ok:
                tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
                tmux_send("./rar2john ~/exp/secret2.rar > ~/exp/s2.hash", 2.5)
                tmux_send("./john --wordlist=/usr/share/john/password.lst ~/exp/s2.hash", 30)
                ok = micro_shot("shots/r2_s02_crack.png")
            if ok:
                tmux_send("rar x -plove ~/exp/secret2.rar /tmp/r2/", 4)
                tmux_send("cat /tmp/r2/secret.txt | head -3", 2)
                ok = micro_shot("shots/r2_s03_verify.png")
        elif stage == "r3a":
            tmux_send("cd ~/exp", 1.5)
            tmux_send("rar a -p20418 secret3.rar secret.txt", 4)
            ok = micro_shot("shots/r3_s01_enc.png")
            if ok:
                tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
                tmux_send("./rar2john ~/exp/secret3.rar > ~/exp/s3.hash", 2.5)
                tmux_send("./john --mask=?d?d?d?d?d ~/exp/s3.hash", 2)
        elif stage == "r3b":
            # 等待破解完成，定期截图
            for i in range(12):
                time.sleep(55)
                pane = tmux_pane()
                print("poll %d: %s" % (i, pane.strip().splitlines()[-1][:100] if pane.strip() else ""))
                if "20418" in pane and ("guess" in pane.lower() or "stopped" in pane.lower()):
                    break
            ok = micro_shot("shots/r3_s02_done.png")
            if ok:
                tmux_send("rar x -p20418 ~/exp/secret3.rar /tmp/r3/", 4)
                tmux_send("cat /tmp/r3/secret.txt | head -3", 2)
                ok = micro_shot("shots/r3_s03_verify.png")
        elif stage == "r4":
            tmux_send("cd ~/exp", 1.5)
            tmux_send("rar a -pjxy742 secret4.rar secret.txt", 4)
            ok = micro_shot("shots/r4_s01_enc.png")
            if ok:
                tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
                tmux_send("./rar2john ~/exp/secret4.rar > ~/exp/s4.hash", 2.5)
                tmux_send("./john --mask=jxy?d?d?d ~/exp/s4.hash", 15)
                ok = micro_shot("shots/r4_s02_crack.png")
            if ok:
                tmux_send("rar x -pjxy742 ~/exp/secret4.rar /tmp/r4/", 4)
                tmux_send("cat /tmp/r4/secret.txt | head -3", 2)
                ok = micro_shot("shots/r4_s03_verify.png")
            if ok:
                tmux_send("./john --show ~/exp/s1.hash ~/exp/s2.hash ~/exp/s3.hash ~/exp/s4.hash", 3)
                ok = micro_shot("shots/r4_s04_summary.png")
    finally:
        vnc_close()
    print("STAGE", stage, "OK" if ok else "INCOMPLETE")
