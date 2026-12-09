import sys
import time
from vncdotool import api

SERVER = "127.0.0.1::5901"
PASSWORD = "123456"

def new_client():
    c = api.connect(SERVER, password=PASSWORD)
    c.timeout = 60
    return c

def shot(client, path):
    client.refreshScreen()
    client.captureScreen(path)
    print("saved", path)

def typetext(client, text):
    for ch in text:
        key = "space" if ch == " " else ch
        client.keyPress(key)
    time.sleep(0.3)

if __name__ == "__main__":
    mode = sys.argv[1]
    c = new_client()
    if mode == "type":
        typetext(c, sys.argv[2])
        if len(sys.argv) > 3 and sys.argv[3] == "enter":
            c.keyPress("enter")
        if len(sys.argv) > 4:
            time.sleep(float(sys.argv[4]))
        if len(sys.argv) > 5:
            shot(c, sys.argv[5])
    elif mode == "key":
        c.keyPress(sys.argv[2])
        if len(sys.argv) > 3:
            time.sleep(float(sys.argv[3]))
        if len(sys.argv) > 4:
            shot(c, sys.argv[4])
    elif mode == "shot":
        time.sleep(float(sys.argv[2]) if len(sys.argv) > 2 else 0)
        shot(c, sys.argv[3] if len(sys.argv) > 3 else "shots/current.png")
    elif mode == "cmd":
        # full: type, enter, wait, shot
        typetext(c, sys.argv[2])
        c.keyPress("enter")
        time.sleep(float(sys.argv[3]))
        shot(c, sys.argv[4])
    c.disconnect()
    print("done")
