import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot, vmrun_out

ok = True
tmux_send("clear", 1.2)
tmux_send("cd ~/exp", 1.5)
tmux_send("rar a -p20418 secret3.rar secret.txt", 4)
ok = micro_shot("shots/r3_s01_enc.png")
if ok:
    tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
    tmux_send("./rar2john ~/exp/secret3.rar > ~/exp/s3.hash", 2.5)
    tmux_send("./john --mask=?d?d?d?d?d ~/exp/s3.hash", 150)
    ok = micro_shot("shots/r3_s02_progress.png")
    print("progress shot:", ok)
    if ok:
        # 轮询等待破解完成（最多12分钟）
        for i in range(14):
            time.sleep(55)
            pane = vmrun_out("tmux capture-pane -t demo -p | tail -4")
            tail = pane.strip().splitlines()[-1][:110] if pane.strip() else ""
            print("poll %d: %s" % (i, tail))
            if "20418" in pane and "completed" in pane.lower():
                break
        ok = micro_shot("shots/r3_s03_done.png")
    if ok:
        tmux_send("rar x -p20418 -o+ ~/exp/secret3.rar /tmp/r3/", 4)
        tmux_send("cat /tmp/r3/secret.txt | head -3", 2)
        ok = micro_shot("shots/r3_s04_verify.png")
print("R3", "OK" if ok else "INCOMPLETE")
