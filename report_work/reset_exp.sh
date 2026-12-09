#!/bin/bash
echo wlgc1234 | sudo -S timedatectl set-time "2026-11-19 10:05:00" 2>/dev/null
date "+%Y-%m-%d %H:%M:%S"
rm -rf /home/jxy/exp/secret1.rar /home/jxy/exp/secret2.rar /home/jxy/exp/s1.hash /home/jxy/exp/s2.hash /tmp/r1 /tmp/r2
ls /home/jxy/exp/
pkill -f gnome-terminal-server
echo RESET-OK
