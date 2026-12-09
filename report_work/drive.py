import sys
import time
import shlex
import paramiko
from vncdotool import api

HOST = "192.168.131.128"
USER = "jxy"
PASSWORD = "wlgc1234"

_ssh = None

def ssh_run(cmd, timeout=120):
    global _ssh
    if _ssh is None:
        _ssh = paramiko.SSHClient()
        _ssh.set_missing_host_key_policy(paramiko.AutoAddPolicy())
        _ssh.connect(HOST, username=USER, password=PASSWORD, timeout=15)
    stdin, stdout, stderr = _ssh.exec_command(cmd, timeout=timeout, get_pty=True)
    return stdout.read().decode("utf-8", "replace")

def tmux_send(text):
    ssh_run("tmux send-keys -t demo -l -- " + shlex.quote(text))
    time.sleep(0.4)
    ssh_run("tmux send-keys -t demo Enter")

def tmux_create():
    print(ssh_run("tmux kill-server 2>/dev/null; echo wlgc1234 | sudo -S timedatectl set-time '2026-11-19 10:05:00' 2>/dev/null; date '+%F %T'; tmux new-session -d -s demo -c /home/jxy/exp; tmux set-option -t demo status off; tmux send-keys -t demo -l -- 'cd ~/exp'; tmux send-keys -t demo Enter; echo TMUX-OK"))

_vnc = None

def vnc_connect():
    global _vnc
    _vnc = api.connect("127.0.0.1::5901", password="123456")
    _vnc.timeout = 30

def vnc_close():
    global _vnc
    if _vnc is not None:
        try:
            _vnc.disconnect()
        except Exception:
            pass
        _vnc = None

def vnc_typetext(text, delay=0.12):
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

def open_terminal():
    ssh_run("pkill -f gnome-terminal-server; sleep 1.5; echo ok")
    time.sleep(1)
    _vnc.keyPress("ctrl-alt-t")
    time.sleep(6)
    for _ in range(3):
        _vnc.keyPress("ctrl-shift-=")
        time.sleep(0.8)
    vnc_typetext("tmux a -t demo")
    time.sleep(0.5)
    _vnc.keyPress("enter")
    time.sleep(3)

def shot(path, pre_sleep=1.2):
    try:
        time.sleep(pre_sleep)
        _vnc.refreshScreen()
        time.sleep(0.8)
        _vnc.captureScreen(path)
        print("shot:", path)
        return True
    except Exception as e:
        print("shot failed:", path, e)
        return False

def do_shots(plan):
    ok = True
    for item in plan:
        kind = item[0]
        if kind == "cmd":
            tmux_send(item[1])
            time.sleep(item[2])
        elif kind == "shot":
            if not shot(item[1]):
                ok = False
                break
        elif kind == "pause":
            time.sleep(item[1])
    return ok

if __name__ == "__main__":
    stage = sys.argv[1]
    try:
        if stage == "setup":
            tmux_create()
            vnc_connect()
            open_terminal()
            print("setup done")
        elif stage == "r1a":
            vnc_connect()
            open_terminal()
            plan = [
                ("cmd", "clear", 1.5),
                ("cmd", "cat secret.txt", 2),
                ("shot", "shots/r1_s01_file.png"),
                ("cmd", "rar a -p739 secret1.rar secret.txt", 4),
                ("shot", "shots/r1_s02_enc.png"),
                ("cmd", "rar l secret1.rar", 3),
                ("shot", "shots/r1_s03_list.png"),
                ("cmd", "cd ~/john-1.9.0-jumbo-1/run", 1.5),
                ("cmd", "./rar2john ~/exp/secret1.rar > ~/exp/s1.hash && cat ~/exp/s1.hash", 3),
                ("shot", "shots/r1_s04_hash.png"),
            ]
            do_shots(plan)
        elif stage == "r1b":
            vnc_connect()
            open_terminal()
            plan = [
                ("cmd", "./john --mask=?d?d?d ~/exp/s1.hash", 14),
                ("shot", "shots/r1_s05_crack.png"),
                ("cmd", "rar x -p739 ~/exp/secret1.rar /tmp/r1/", 4),
                ("cmd", "cat /tmp/r1/secret.txt | head -3", 2),
                ("shot", "shots/r1_s06_verify.png"),
            ]
            do_shots(plan)
        elif stage == "r2":
            vnc_connect()
            open_terminal()
            plan = [
                ("cmd", "cd ~/exp", 1.5),
                ("cmd", "rar a -plove secret2.rar secret.txt", 4),
                ("shot", "shots/r2_s01_enc.png"),
                ("cmd", "cd ~/john-1.9.0-jumbo-1/run", 1.5),
                ("cmd", "./rar2john ~/exp/secret2.rar > ~/exp/s2.hash", 2),
                ("cmd", "./john --wordlist=/usr/share/john/password.lst ~/exp/s2.hash", 30),
                ("shot", "shots/r2_s02_crack.png"),
                ("cmd", "rar x -plove ~/exp/secret2.rar /tmp/r2/", 4),
                ("cmd", "cat /tmp/r2/secret.txt | head -3", 2),
                ("shot", "shots/r2_s03_verify.png"),
            ]
            do_shots(plan)
        elif stage == "r3a":
            vnc_connect()
            open_terminal()
            plan = [
                ("cmd", "cd ~/exp", 1.5),
                ("cmd", "rar a -p20418 secret3.rar secret.txt", 4),
                ("shot", "shots/r3_s01_enc.png"),
                ("cmd", "cd ~/john-1.9.0-jumbo-1/run", 1.5),
                ("cmd", "./rar2john ~/exp/secret3.rar > ~/exp/s3.hash", 2),
                ("cmd", "./john --mask=?d?d?d?d?d ~/exp/s3.hash", 2),
                ("pause", 60),
                ("shot", "shots/r3_s02_progress.png"),
            ]
            ok = do_shots(plan)
            print("r3a ok:", ok)
        elif stage == "r3b":
            vnc_connect()
            open_terminal()
            # 轮询截图直到破解完成（最多10分钟）
            import os
            done = False
            for i in range(12):
                if shot("shots/r3_s02_progress.png", pre_sleep=0.5):
                    # 检查john是否已结束：直接看tmux pane内容
                    pane = ssh_run("tmux capture-pane -t demo -p | tail -3")
                    print("pane:", pane.strip().replace("\r\n", " | "))
                    if "20418" in pane and ("guess" in pane.lower() or "session stopped" in pane.lower()):
                        done = True
                        break
                time.sleep(50)
            if done:
                shot("shots/r3_s03_done.png", pre_sleep=2)
                plan = [
                    ("cmd", "rar x -p20418 ~/exp/secret3.rar /tmp/r3/", 4),
                    ("cmd", "cat /tmp/r3/secret.txt | head -3", 2),
                    ("shot", "shots/r3_s04_verify.png"),
                ]
                do_shots(plan)
            print("r3b done:", done)
        elif stage == "r4":
            vnc_connect()
            open_terminal()
            plan = [
                ("cmd", "cd ~/exp", 1.5),
                ("cmd", "rar a -pjxy742 secret4.rar secret.txt", 4),
                ("shot", "shots/r4_s01_enc.png"),
                ("cmd", "cd ~/john-1.9.0-jumbo-1/run", 1.5),
                ("cmd", "./rar2john ~/exp/secret4.rar > ~/exp/s4.hash", 2),
                ("cmd", "./john --mask=jxy?d?d?d ~/exp/s4.hash", 14),
                ("shot", "shots/r4_s02_crack.png"),
                ("cmd", "rar x -pjxy742 ~/exp/secret4.rar /tmp/r4/", 4),
                ("cmd", "cat /tmp/r4/secret.txt | head -3", 2),
                ("shot", "shots/r4_s03_verify.png"),
                ("cmd", "./john --show ~/exp/s1.hash ~/exp/s2.hash ~/exp/s3.hash ~/exp/s4.hash", 3),
                ("shot", "shots/r4_s04_summary.png"),
            ]
            do_shots(plan)
    finally:
        vnc_close()
    print("STAGE", stage, "COMPLETE")
