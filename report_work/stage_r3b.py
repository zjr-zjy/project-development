import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

tmux_send("cp john.pot john.pot.bak", 1.5)
tmux_send("rm john.pot", 1.2)
tmux_send("clear", 1.2)
tmux_send("./john --mask=?d?d?d?d?d ~/exp/s3.hash", 290)
ok = micro_shot("shots/r3_s03_done.png")
if ok:
    tmux_send("cat john.pot.bak >> john.pot", 1.5)
print("R3B", "OK" if ok else "INCOMPLETE")
