import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

# 1. 立即拍摄当前破解完成画面
ok1 = micro_shot("shots/r3_s03_done.png")
print("r3_s03_done:", ok1)

# 2. pot 去重（后台任务可能追加了重复行）
tmux_send("sort -u john.pot > john.pot.tmp && mv john.pot.tmp john.pot", 1.5)

# 3. 补拍 r3_s04 验证
tmux_send("clear", 1.2)
tmux_send("rar x -p20418 -o+ ~/exp/secret3.rar /tmp/r3/", 4)
tmux_send("cat /tmp/r3/secret.txt | head -3", 2)
ok2 = micro_shot("shots/r3_s04_verify.png")
print("r3_s04_verify:", ok2)

# 4. 补拍 r1_s04 哈希特写
tmux_send("clear", 1.2)
tmux_send("cat ~/exp/s1.hash", 2)
ok3 = micro_shot("shots/r1_s04_hash.png")
print("r1_s04_hash:", ok3)

# 5. 补拍 r1_s06 干净的第一轮验证
tmux_send("clear", 1.2)
tmux_send("rar x -p739 -o+ ~/exp/secret1.rar /tmp/r1/", 4)
tmux_send("cat /tmp/r1/secret.txt | head -3", 2)
ok4 = micro_shot("shots/r1_s06_verify.png")
print("r1_s06_verify:", ok4)
print("RETAKE", "OK" if all([ok1, ok2, ok3, ok4]) else "PARTIAL")
