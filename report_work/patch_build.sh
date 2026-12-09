#!/bin/bash
cd /home/jxy/john-1.9.0-jumbo-1/src || exit 1
python3 - <<'PYEOF'
s = open('blake2.h').read()
s = s.replace('JTR_ALIGN( 64 ) typedef struct', 'typedef struct')
open('blake2.h', 'w').write(s)
print('patched, remaining align marks:', s.count('JTR_ALIGN( 64 ) typedef'))
PYEOF
nohup setsid bash -c 'make -j2 -f Makefile.legacy linux-x86-64 > /tmp/john_build5.log 2>&1; echo EXIT-CODE=$? >> /tmp/john_build5.log' < /dev/null > /dev/null 2>&1 &
sleep 20
tail -2 /tmp/john_build5.log
