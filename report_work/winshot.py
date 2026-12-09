import sys
import time
import ctypes
import win32gui
import win32ui
import win32con
import win32api
from PIL import Image

def find_vmware_window():
    result = []
    def cb(hwnd, _):
        if win32gui.IsWindowVisible(hwnd):
            title = win32gui.GetWindowText(hwnd)
            if "VMware" in title and ("Ubuntu" in title or "虚拟机" in title):
                result.append((hwnd, title))
    win32gui.EnumWindows(cb, None)
    return result

def capture(hwnd, out_path, client_only=True):
    l, t, r, b = win32gui.GetClientRect(hwnd)
    w, h = r - l, b - t
    if w <= 0 or h <= 0:
        raise RuntimeError("empty client rect")
    hwnd_dc = win32gui.GetWindowDC(hwnd) if not client_only else win32gui.GetDC(hwnd)
    mfc_dc = win32ui.CreateDCFromHandle(hwnd_dc)
    save_dc = mfc_dc.CreateCompatibleDC()
    bmp = win32ui.CreateBitmap()
    bmp.CreateCompatibleBitmap(mfc_dc, w, h)
    save_dc.SelectObject(bmp)
    # PW_CLIENTONLY(1) | PW_RENDERFULLCONTENT(2)
    flags = 3 if client_only else 2
    res = ctypes.windll.user32.PrintWindow(hwnd, save_dc.GetSafeHdc(), flags)
    if not res:
        # 退回 BitBlt
        save_dc.BitBlt((0, 0), (w, h), mfc_dc, (0, 0), win32con.SRCCOPY)
    info = bmp.GetInfo()
    data = bmp.GetBitmapBits(True)
    img = Image.frombuffer("RGB", (info["bmWidth"], info["bmHeight"]), data, "raw", "BGRX", 0, 1)
    img.save(out_path)
    win32gui.DeleteObject(bmp.GetHandle())
    save_dc.DeleteDC()
    mfc_dc.DeleteDC()
    win32gui.ReleaseDC(hwnd, hwnd_dc)
    print("saved", out_path, w, "x", h)

if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "shots/win_test.png"
    wins = find_vmware_window()
    print("found:", wins)
    if not wins:
        sys.exit(1)
    hwnd = wins[0][0]
    win32gui.SetForegroundWindow(hwnd)
    time.sleep(0.8)
    capture(hwnd, out)
