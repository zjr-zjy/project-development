#!/bin/bash
echo wlgc1234 | sudo -S timedatectl set-time "2026-11-19 10:05:00" > /dev/null 2>&1
date "+%F %T"
cd /home/jxy/exp
ls -la
echo "--- hashes ---"
ls -la *.hash 2>/dev/null
echo "--- tmux ---"
tmux kill-server 2>/dev/null
tmux new-session -d -s demo -c /home/jxy/exp
tmux set-option -t demo status off
tmux send-keys -t demo -l -- "cd ~/exp"
tmux send-keys -t demo Enter
echo TMUX-READY
