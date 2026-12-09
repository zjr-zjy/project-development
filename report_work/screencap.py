import sys
import time
import win32gui
import win32ui
import win32con
from PIL import Image

def full_screen_capture(out_path):
    w = win32api.GetSystemMetrics(0)
    h = win32api.GetSystemMetrics(1)
    dc = win32gui.GetDC(0)
    mfc = win32ui.CreateDCFromHandle(dc)
    save = mfc.CreateCompatibleDC()
    bmp = win32ui.CreateBitmap()
    bmp.CreateCompatibleBitmap(mfc, w, h)
    save.SelectObject(bmp)
    save.BitBlt((0, 0), (w, h), mfc, (0, 0), win32con.SRCCOPY)
    info = bmp.GetInfo()
    data = bmp.GetBitmapBits(True)
    img = Image.frombuffer("RGB", (info["bmWidth"], info["bmHeight"]), data, "raw", "BGRX", 0, 1)
    img.save(out_path)
    print("saved", out_path, w, "x", h)

import win32api
full_screen_capture(sys.argv[1] if len(sys.argv) > 1 else "shots/screen_test.png")
