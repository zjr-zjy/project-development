import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import vmrun_out

out = vmrun_out("tmux ls 2>&1; echo ---; tmux capture-pane -t demo -p 2>&1 | tail -25")
print(out)
