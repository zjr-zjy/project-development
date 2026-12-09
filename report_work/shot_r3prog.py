import time
import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import tmux_send, micro_shot

# 向运行中的john发送空格触发状态输出（不影响破解）
tmux_send(" ", 4)
ok = micro_shot("shots/r3_s02_progress.png")
print("PROGRESS SHOT", "OK" if ok else "INCOMPLETE")
