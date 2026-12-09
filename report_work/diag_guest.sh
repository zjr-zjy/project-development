#!/bin/bash
echo "=== sessions ==="
loginctl list-sessions --no-legend 2>/dev/null
echo "=== gnome-shell ==="
ps aux | grep gnome-shell | grep -v grep | head -2
echo "=== Xwayland ==="
ps aux | grep Xwayland | grep -v grep | head -1
echo "=== gdm ==="
systemctl is-active gdm 2>/dev/null
