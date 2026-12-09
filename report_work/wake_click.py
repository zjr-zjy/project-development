import sys
import time
import win32gui
import win32api
import win32con
import ctypes

def find_vmware_window():
    result = []
    def cb(hwnd, _):
        if win32gui.IsWindowVisible(hwnd):
            title = win32gui.GetWindowText(hwnd)
            if "VMware" in title and "Ubuntu" in title:
                result.append(hwnd)
    win32gui.EnumWindows(cb, None)
    return result[0] if result else None

hwnd = find_vmware_window()
print("hwnd:", hwnd)
win32gui.SetForegroundWindow(hwnd)
time.sleep(1)
# 获取窗口矩形，点击其显示区中心
l, t, r, b = win32gui.GetWindowRect(hwnd)
cx = (l + r) // 2
cy = t + (b - t) // 2 + 30
print("click at", cx, cy)
ctypes.windll.user32.SetCursorPos(cx, cy)
win32api.mouse_event(win32con.MOUSEEVENTF_LEFTDOWN, 0, 0, 0, 0)
time.sleep(0.15)
win32api.mouse_event(win32con.MOUSEEVENTF_LEFTUP, 0, 0, 0, 0)
print("clicked")
