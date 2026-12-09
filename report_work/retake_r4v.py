import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

tmux_send("clear", 1.2)
tmux_send("rar x -pjxy104 -o+ ~/exp/secret4.rar /tmp/r4/", 4)
tmux_send("cat /tmp/r4/secret.txt | head -3", 2)
ok = micro_shot("shots/r4_s03_verify.png")
print("R4V", "OK" if ok else "INCOMPLETE")
