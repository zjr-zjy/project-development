import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

tmux_send("rm -f john.pot", 1.5)
tmux_send("clear", 1.2)
tmux_send("./john --mask=?d?d?d ~/exp/s1.hash", 15)
ok = micro_shot("shots/r1_s05_crack.png")
print("R1B4", "OK" if ok else "INCOMPLETE")
