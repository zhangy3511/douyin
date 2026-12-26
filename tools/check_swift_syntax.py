#!/usr/bin/env python3
"""Linux 可跑的 iOS Swift 语法检查（tree-sitter，只做语法解析，不做类型检查）。

依赖：pip install tree_sitter tree_sitter_swift
用法：python3 tools/check_swift_syntax.py [ios/StreakKeeper]
"""
import glob
import os
import sys

try:
    import tree_sitter_swift as tss
    from tree_sitter import Language, Parser
except ImportError:
    print("请先安装：pip install tree_sitter tree_sitter_swift")
    sys.exit(2)

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TARGET = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "ios", "StreakKeeper")

parser = Parser(Language(tss.language()))


def walk(node, out):
    if node.type == "ERROR" or node.is_missing:
        out.append(node)
    for child in node.children:
        walk(child, out)


files = sorted(glob.glob(os.path.join(TARGET, "*.swift")))
if not files:
    print(f"未找到 Swift 文件：{TARGET}")
    sys.exit(2)

bad = 0
for path in files:
    src = open(path, encoding="utf-8").read()
    errs = []
    walk(parser.parse(src.encode("utf-8")).root_node, errs)
    name = os.path.relpath(path, ROOT)
    if errs:
        bad += 1
        print(f"FAIL {name}")
        lines = src.splitlines()
        for e in errs[:6]:
            row = e.start_point[0]
            text = lines[row][:120] if row < len(lines) else ""
            print(f"  {e.type} {e.start_point}->{e.end_point}: {text}")
    else:
        print(f"OK   {name} ({len(src.splitlines())} lines)")

print(f"\n{len(files)} 个 Swift 文件，{bad} 个有语法错误")
sys.exit(0 if bad == 0 else 1)
