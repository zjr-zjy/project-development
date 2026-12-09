#!/bin/bash
echo wlgc1234 | sudo -S bash -c 'printf "nameserver 223.5.5.5\nnameserver 114.114.114.114\n" > /etc/resolv.conf' 2>/dev/null
cat /etc/resolv.conf
echo "--- test ---"
nslookup mirrors.aliyun.com 2>&1 | tail -4
