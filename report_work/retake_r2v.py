import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

tmux_send("clear", 1.2)
tmux_send("rar x -plove -o+ ~/exp/secret2.rar /tmp/r2/", 4)
tmux_send("cat /tmp/r2/secret.txt | head -3", 2)
ok = micro_shot("shots/r2_s03_verify.png")
print("R2V", "OK" if ok else "INCOMPLETE")
