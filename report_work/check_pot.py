import sys
sys.path.insert(0, r"c:\Users\祝暥\Desktop\11\report_work")
from go import vmrun_out, tmux_send

out = vmrun_out("ls -la /home/jxy/.john/ 2>/dev/null; echo ---; ls /home/jxy/john-1.9.0-jumbo-1/run/*.pot 2>/dev/null; echo ---; find /home/jxy -name 'john.pot' 2>/dev/null")
print(out)
print("=== pane tail ===")
pane = vmrun_out("tmux capture-pane -t demo -p | tail -6")
print(pane)
