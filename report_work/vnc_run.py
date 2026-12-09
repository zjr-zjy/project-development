import sys
import time
from vncdotool import command

SERVER = "127.0.0.1::5901"
PASSWORD = "123456"

def main():
    # usage: python vnc_run.py "command text" [wait_seconds] [output_png]
    text = sys.argv[1]
    wait = float(sys.argv[2]) if len(sys.argv) > 2 else 0
    out = sys.argv[3] if len(sys.argv) > 3 else None
    args = ["-s", SERVER, "-p", PASSWORD, "--verbose", "type", text, "key", "enter"]
    if wait:
        args += ["pause", str(int(wait * 1000))]
    if out:
        args += ["capture", out]
    command.vncdo(args)
    print("vnc_run done")

if __name__ == "__main__":
    main()
