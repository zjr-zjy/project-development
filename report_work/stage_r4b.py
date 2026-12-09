import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

tmux_send("cp john.pot john.pot.bak2", 1.5)
tmux_send("rm john.pot", 1.2)
tmux_send("clear", 1.2)
tmux_send("./john --mask=jxy?d?d?d ~/exp/s4.hash", 14)
ok = micro_shot("shots/r4_s02_crack.png")
if ok:
    tmux_send("cat john.pot.bak2 >> john.pot", 1.5)
    tmux_send("sort -u john.pot > john.pot.tmp && mv john.pot.tmp john.pot", 1.5)
print("R4B", "OK" if ok else "INCOMPLETE")
