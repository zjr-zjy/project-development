import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

tmux_send("cp john.pot john.pot.bak", 1.5)
tmux_send("rm john.pot", 1.2)
tmux_send("clear", 1.2)
tmux_send("./john --wordlist=/usr/share/john/password.lst ~/exp/s2.hash", 6)
ok = micro_shot("shots/r2_s02a_running.png")
tmux_send("", 24)
ok = micro_shot("shots/r2_s02_crack.png")
if ok:
    tmux_send("cat john.pot.bak >> john.pot", 1.5)
print("R2B", "OK" if ok else "INCOMPLETE")
