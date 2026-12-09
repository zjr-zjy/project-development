#!/bin/bash
cat > /home/jxy/exp/secret.txt << 'EOF'
《网络安全技术》加解密对抗实验测试文件
班级：网络工程2401  姓名：蒋兴宇  学号：3248921104
本文件为课堂对抗练习的模拟"机密"材料，仅用于口令加密与破解测试。
若破解成功，请阅读此行验证：The quick brown fox jumps over the lazy dog.
EOF
rm -rf /home/jxy/exp/secret1.rar /home/jxy/exp/secret2.rar /home/jxy/exp/s1.hash /home/jxy/exp/s2.hash /tmp/r1 /tmp/r2
ls -la /home/jxy/exp/
pkill -f gnome-terminal-server
echo RESET2-OK
