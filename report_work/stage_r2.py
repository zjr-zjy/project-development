import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

ok = True
tmux_send("clear", 1.2)
tmux_send("cd ~/exp", 1.5)
tmux_send("rar a -plove secret2.rar secret.txt", 4)
ok = micro_shot("shots/r2_s01_enc.png")
if ok:
    tmux_send("cd ~/john-1.9.0-jumbo-1/run", 1.5)
    tmux_send("./rar2john ~/exp/secret2.rar > ~/exp/s2.hash", 2.5)
    tmux_send("./john --wordlist=/usr/share/john/password.lst ~/exp/s2.hash", 32)
    ok = micro_shot("shots/r2_s02_crack.png")
if ok:
    tmux_send("rar x -plove -o+ ~/exp/secret2.rar /tmp/r2/", 4)
    tmux_send("cat /tmp/r2/secret.txt | head -3", 2)
    ok = micro_shot("shots/r2_s03_verify.png")
print("R2", "OK" if ok else "INCOMPLETE")
