import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

ok = True
tmux_send("clear", 1.2)
tmux_send("cd ~/exp", 1.5)
tmux_send("rar a -pjxy104 secret4.rar secret.txt", 4)
ok = micro_shot("shots/r4_s01_enc.png")
if ok:
    tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
    tmux_send("./rar2john ~/exp/secret4.rar > ~/exp/s4.hash", 2.5)
    tmux_send("./john --mask=jxy?d?d?d ~/exp/s4.hash", 15)
    ok = micro_shot("shots/r4_s02_crack.png")
if ok:
    tmux_send("rar x -pjxy104 -o+ ~/exp/secret4.rar /tmp/r4/", 4)
    tmux_send("cat /tmp/r4/secret.txt | head -3", 2)
    ok = micro_shot("shots/r4_s03_verify.png")
if ok:
    tmux_send("clear", 1.2)
    tmux_send("./john --show ~/exp/s1.hash ~/exp/s2.hash ~/exp/s3.hash ~/exp/s4.hash", 3)
    ok = micro_shot("shots/r4_s04_summary.png")
print("R4", "OK" if ok else "INCOMPLETE")
