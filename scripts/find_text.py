# -*- coding: utf-8 -*-
"""在 uiautomator 导出的界面里找文字，输出中心点坐标。用法：find_text.py ui.xml 文字"""
import re
import sys
import xml.etree.ElementTree as ET

for node in reversed(list(ET.parse(sys.argv[1]).iter("node"))):
    if sys.argv[2] in node.get("text", "") or sys.argv[2] in node.get("content-desc", ""):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
else:
    sys.exit("界面上没有：" + sys.argv[2])
