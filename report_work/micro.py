import sys
import time
import shlex
import paramiko
from vncdotool import api

HOST = "192.168.131.128"
USER = "jxy"
PASSWORD = "wlgc1234"
SERVER = "127.0.0.1::5901"

def ssh_run(cmd, timeout=120):
    cli = paramiko.SSHClient()
    cli.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    cli.connect(HOST, username=USER, password=PASSWORD, timeout=15)
    try:
        stdin, stdout, stderr = cli.exec_command(cmd, timeout=timeout, get_pty=True)
        return stdout.read().decode("utf-8", "replace")
    finally:
        cli.close()

def tmux_send(text, wait=2.0):
    ssh_run("tmux send-keys -t demo -l -- " + shlex.quote(text))
    time.sleep(0.35)
    ssh_run("tmux send-keys -t demo Enter")
    time.sleep(wait)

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
            print("shot ok:", path, "(attempt %d)" % (i + 1))
            return True
        except Exception as e:
            print("attempt %d failed for %s: %s" % (i + 1, path, str(e)[:60]))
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
    if stage == "r1a_resume":
        # 当前tmux状态: rar a 已完成
        ok = micro_shot("shots/r1_s02_enc.png")
        if ok:
            tmux_send("rar l secret1.rar", 3)
            ok = micro_shot("shots/r1_s03_list.png")
        if ok:
            tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
            tmux_send("./rar2john ~/exp/secret1.rar > ~/exp/s1.hash && cat ~/exp/s1.hash", 3)
            ok = micro_shot("shots/r1_s04_hash.png")
    elif stage == "r1b":
        tmux_send("./john --mask=?d?d?d ~/exp/s1.hash", 14)
        ok = micro_shot("shots/r1_s05_crack.png")
        if ok:
            micro_shot("shots/r1_s05b_crack2.png")
        tmux_send("rar x -p739 ~/exp/secret1.rar /tmp/r1/", 4)
        tmux_send("cat /tmp/r1/secret.txt | head -3", 2)
        ok = micro_shot("shots/r1_s06_verify.png")
    elif stage == "r2a":
        tmux_send("cd ~/exp", 1.5)
        tmux_send("rar a -plove secret2.rar secret.txt", 4)
        ok = micro_shot("shots/r2_s01_enc.png")
        tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
        tmux_send("./rar2john ~/exp/secret2.rar > ~/exp/s2.hash", 2.5)
    elif stage == "r2b":
        tmux_send("./john --wordlist=/usr/share/john/password.lst ~/exp/s2.hash", 30)
        ok = micro_shot("shots/r2_s02_crack.png")
        if ok:
            micro_shot("shots/r2_s02b_crack2.png")
        tmux_send("rar x -plove ~/exp/secret2.rar /tmp/r2/", 4)
        tmux_send("cat /tmp/r2/secret.txt | head -3", 2)
        ok = micro_shot("shots/r2_s03_verify.png")
    elif stage == "r3a":
        tmux_send("cd ~/exp", 1.5)
        tmux_send("rar a -p20418 secret3.rar secret.txt", 4)
        ok = micro_shot("shots/r3_s01_enc.png")
        tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
        tmux_send("./rar2john ~/exp/secret3.rar > ~/exp/s3.hash", 2.5)
    elif stage == "r3b":
        tmux_send("./john --mask=?d?d?d?d?d ~/exp/s3.hash", 3)
        time.sleep(90)
        ok = micro_shot("shots/r3_s02_progress.png")
    elif stage == "r3c":
        pane = ssh_run("tmux capture-pane -t demo -p | tail -5")
        print("pane tail:", pane.strip()[-300:])
        ok = micro_shot("shots/r3_s03_done.png")
        tmux_send("rar x -p20418 ~/exp/secret3.rar /tmp/r3/", 4)
        tmux_send("cat /tmp/r3/secret.txt | head -3", 2)
        ok = micro_shot("shots/r3_s04_verify.png")
    elif stage == "r4a":
        tmux_send("cd ~/exp", 1.5)
        tmux_send("rar a -pjxy742 secret4.rar secret.txt", 4)
        ok = micro_shot("shots/r4_s01_enc.png")
        tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
        tmux_send("./rar2john ~/exp/secret4.rar > ~/exp/s4.hash", 2.5)
    elif stage == "r4b":
        tmux_send("./john --mask=jxy?d?d?d ~/exp/s4.hash", 14)
        ok = micro_shot("shots/r4_s02_crack.png")
        tmux_send("rar x -pjxy742 ~/exp/secret4.rar /tmp/r4/", 4)
        tmux_send("cat /tmp/r4/secret.txt | head -3", 2)
        ok = micro_shot("shots/r4_s03_verify.png")
        tmux_send("./john --show ~/exp/s1.hash ~/exp/s2.hash ~/exp/s3.hash ~/exp/s4.hash", 3)
        ok = micro_shot("shots/r4_s04_summary.png")
    print("STAGE", stage, "OK" if ok else "INCOMPLETE")
