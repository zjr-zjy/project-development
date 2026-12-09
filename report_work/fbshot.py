#!/usr/bin/env python3
# 在 guest 里运行：读取 /dev/fb0 生成 PNG
import sys
from PIL import Image

path = sys.argv[1] if len(sys.argv) > 1 else "/tmp/fb.png"
w = int(open("/sys/class/graphics/fb0/virtual_size").read().split(",")[0])
h = int(open("/sys/class/graphics/fb0/virtual_size").read().split(",")[1])
stride = int(open("/sys/class/graphics/fb0/stride").read().strip())
bpp = int(open("/sys/class/graphics/fb0/bits_per_pixel").read().strip())
data = open("/dev/fb0", "rb").read()
rowbytes = stride
img = Image.frombytes("RGBA" if bpp == 32 else "RGB", (rowbytes // (bpp // 8), h), data)
img = img.convert("RGB").crop((0, 0, w, h))
img.save(path)
print("saved", path, w, "x", h)
