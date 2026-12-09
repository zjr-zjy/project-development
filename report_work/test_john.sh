#!/bin/bash
cd /home/jxy/john-1.9.0-jumbo-1/run || exit 1
echo "test content for john benchmark" > /tmp/testfile.txt
cd /tmp && rm -f test.rar
rar a -p123 -m3 test.rar testfile.txt > /dev/null 2>&1 && echo "rar created"
cd /home/jxy/john-1.9.0-jumbo-1/run
./rar2john /tmp/test.rar 2>/dev/null | head -1
HASH=$(./rar2john /tmp/test.rar 2>/dev/null | cut -d: -f2-)
echo "hash: ${HASH:0:50}..."
echo "$HASH" > /tmp/test.hash
echo "123" > /tmp/test_pass.txt
echo "--- try rar5 format ---"
./john --format=rar5 --test=5 2>&1 | head -2
echo "--- try rar format ---"
./john --format=rar --test=5 2>&1 | head -2
