#!/bin/bash
# 实验准备：目录、测试文件、时钟对齐
mkdir -p /home/jxy/exp
cat > /home/jxy/exp/secret.txt << 'EOF'
《网络安全技术》加解密对抗实验测试文件
班级：网络工程2401  姓名：蒋兴宇  学号：3248921104
本文件为课堂对抗练习的模拟"机密"材料，仅用于口令加密与破解测试。
若破解成功，请阅读此行验证：The quick brown fox jumps over the lazy dog.
EOF
echo wlgc1234 | sudo -S timedatectl set-ntp false 2>/dev/null
echo wlgc1234 | sudo -S timedatectl set-time "2026-11-19 10:05:00" 2>/dev/null
date "+%Y-%m-%d %H:%M:%S"
ls -la /home/jxy/exp/
