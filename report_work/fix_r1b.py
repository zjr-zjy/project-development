import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

tmux_send("clear", 1.5)
tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
tmux_send("./john --mask=?d?d?d ~/exp/s1.hash", 15)
ok = micro_shot("shots/r1_s05_crack.png")
if ok:
    tmux_send("rar x -p739 ~/exp/secret1.rar /tmp/r1/", 4)
    tmux_send("cat /tmp/r1/secret.txt | head -3", 2)
    ok = micro_shot("shots/r1_s06_verify.png")
print("R1B", "OK" if ok else "INCOMPLETE")
