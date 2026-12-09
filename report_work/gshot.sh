#!/bin/bash
# 用法: gshot.sh <输出路径>
export XDG_RUNTIME_DIR=/run/user/1000
export DBUS_SESSION_BUS_ADDRESS=unix:path=/run/user/1000/bus
gnome-screenshot -f "$1" 2>/dev/null
ls -la "$1" 2>/dev/null | awk '{print $5, $9}'
