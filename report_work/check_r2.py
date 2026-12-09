import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import vmrun_out

pane = vmrun_out("tmux capture-pane -t demo -p | tail -12")
print(pane)
