import sys
import time
from vncdotool import command

SERVER = "127.0.0.1::5901"
PASSWORD = "123456"

def main():
    out = sys.argv[1]
    args = ["-s", SERVER, "-p", PASSWORD, "pause", "500", "capture", out]
    command.vncdo(args)
    print("shot saved:", out)

if __name__ == "__main__":
    main()
