#!/usr/bin/env python3
"""用 Chromium + 本地 Mock 聊天页端到端验证 shared/automation.js。

覆盖：虚拟列表联系人采集、正常发送、搜索兜底、XHR 发送、回执失败、
无回执无气泡判失败、触发风控、登录失效、同名会话拦截。
"""
from __future__ import annotations

import json
import shutil
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlparse

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent
AUTOMATION_JS = ROOT.parent / "shared" / "automation.js"
MOCK_HTML = ROOT / "mock_chat.html"


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass

    def _send(self, code, body: bytes, ctype="text/html; charset=utf-8"):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        path = urlparse(self.path).path
        if path in ("/chat", "/"):
            self._send(200, MOCK_HTML.read_bytes())
        else:
            self._send(404, b"not found", "text/plain")

    def do_POST(self):
        path = urlparse(self.path).path
        if not path.endswith("/message/send"):
            self._send(404, b"{}", "application/json")
            return
        length = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(length) if length else b"{}"
        try:
            text = json.loads(raw.decode("utf-8")).get("text", "")
        except Exception:
            text = ""
        if "模拟中断" in text:
            self._send(500, b"upstream error", "text/plain")
            return
        if "违规内容" in text:
            body = {"status_code": 3, "status_msg": "内容涉嫌违规", "data": {}}
        else:
            body = {"status_code": 0, "status_msg": "ok", "data": {"server_message_id": "msg_mock_1"}}
        self._send(200, json.dumps(body).encode("utf-8"), "application/json")


def start_server() -> tuple[ThreadingHTTPServer, str]:
    srv = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv, f"http://127.0.0.1:{srv.server_address[1]}"


RESULTS: list[tuple[str, bool, str]] = []


def check(name: str, cond: bool, detail: str = ""):
    RESULTS.append((name, bool(cond), detail))
    print(("PASS  " if cond else "FAIL  ") + name + (f"  -> {detail}" if detail else ""))


def new_page(browser, base: str, query: str = ""):
    page = browser.new_page(viewport={"width": 1280, "height": 720})
    page.add_init_script(path=str(AUTOMATION_JS))
    page.goto(base + "/chat" + query, wait_until="load")
    page.wait_for_function("window.__skReady === true", timeout=5000)
    return page


def api(page, method: str, args: dict | None = None):
    return page.evaluate("([m, a]) => window.__sk.api[m](a)", [method, args or {}])


def main() -> int:
    srv, base = start_server()
    exe = shutil.which("chromium") or shutil.which("chromium-browser")
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=exe, args=["--no-sandbox"])
        try:
            # 1) 同步联系人（虚拟列表全量滚动、火花/头像解析）
            page = new_page(browser, base)
            t0 = time.time()
            res = api(page, "collectContacts", {"maxRounds": 40})
            items = res.get("items") or []
            names = [x["name"] for x in items]
            check("同步联系人 ok", res.get("ok") is True, f"elapsed={time.time()-t0:.1f}s items={len(items)}")
            check("同步到全部唯一好友", len(items) == 82 and len(set(names)) == 82, f"items={len(items)} unique={len(set(names))}")
            check("包含最后一位好友（滚动到底）", "好友078" in names, f"last={names[-1] if names else None}")
            xm = next((x for x in items if x["name"] == "小满"), None)
            check("解析火花天数与头像", bool(xm) and xm["streak"] == 4 and "100x100/0.jpeg" in xm["avatar"], str(xm))
            ak = next((x for x in items if x["name"] == "阿凯"), None)
            check("解析第二位好友", bool(ak) and ak["streak"] == 11, str(ak))

            # 2) 正常发送（fetch + 回执 + 气泡）
            r = api(page, "sendTo", {"name": "小满", "message": "🔥 续火啦"})
            bubble = page.locator("#msgs .bubble", has_text="🔥 续火啦").count()
            check("正常发送成功", r.get("ok") is True and bubble >= 1, f"{r} bubble={bubble}")
            check("回执被捕获（status_code=0）", bool(r.get("receipt")) and r["receipt"].get("status_code") == 0, str(r.get("receipt")))

            # 3) 第二个好友（应正确切换会话，不能错发）
            r = api(page, "sendTo", {"name": "阿凯", "message": "早安，今天也要续火"})
            header = page.locator("#chatHeader").inner_text()
            bubble = page.locator("#msgs .bubble", has_text="早安，今天也要续火").count()
            check("切换好友并发送", r.get("ok") is True and header == "阿凯" and bubble >= 1, f"header={header} {r}")

            # 3b) 普通好友（没有火花标识）同样可以正常发送 —— 不要求是火花好友
            plain = next((x for x in items if x["streak"] == 0 and x["name"].startswith("好友")), None)
            check("无火花好友也被同步列出", bool(plain), str(plain))
            plain_name = plain["name"] if plain else "好友011"
            r = api(page, "sendTo", {"name": plain_name, "message": "普通好友也续上"})
            header = page.locator("#chatHeader").inner_text()
            bubble = page.locator("#msgs .bubble", has_text="普通好友也续上").count()
            check("无火花好友也能正常发送", r.get("ok") is True and header == plain_name and bubble >= 1, f"name={plain_name} header={header} {r}")

            # 4) 搜索兜底（不在会话列表里的好友）
            t0 = time.time()
            r = api(page, "sendTo", {"name": "只搜得到A", "message": "搜索来的续火"})
            header = page.locator("#chatHeader").inner_text()
            bubble = page.locator("#msgs .bubble", has_text="搜索来的续火").count()
            check("搜索兜底打开并发送", r.get("ok") is True and header == "只搜得到A" and bubble >= 1, f"{time.time()-t0:.1f}s {r} header={header} bubble={bubble}")

            # 5) XHR 路径（回执监听 hook XMLHttpRequest）
            r = api(page, "sendTo", {"name": "小满", "message": "XHR测试续火"})
            check("XHR 发送成功", r.get("ok") is True and r.get("receipt", {}).get("status_code") == 0, str(r))

            # 6) 回执 status_code=3（安全审核拦截）→ 必须失败
            r = api(page, "sendTo", {"name": "小满", "message": "违规内容测试"})
            check("回执非 0 判定失败", r.get("ok") is False and r.get("receipt", {}).get("status_code") == 3 and "安全审核" in r.get("why", ""), str(r))

            # 7) 无回执 + 无气泡（输入框被清空）→ 必须失败，不能假成功
            r = api(page, "sendTo", {"name": "小满", "message": "模拟中断"})
            check("无回执无气泡判定失败", r.get("ok") is False and "未核实到新消息" in r.get("why", ""), str(r))

            # 8) 有回执但气泡未渲染 → 以回执为准（成功）
            r = api(page, "sendTo", {"name": "小满", "message": "回执兜底@nobubble"})
            check("有回执无气泡仍成功", r.get("ok") is True and bool(r.get("receipt")), str(r))

            # 9) 触发风控（页面出现「操作太频繁」）→ 停止并标记 rateLimited
            r = api(page, "sendTo", {"name": "小满", "message": "触发风控"})
            check("触发风控短路", r.get("ok") is False and r.get("rateLimited") is True, str(r))

            page.close()

            # 10) 同名会话拦截（页面顶部同时渲染两个同名会话时）
            page = new_page(browser, base)
            r = api(page, "sendTo", {"name": "重名好友", "message": "不应该发出去"})
            check("同名会话拒绝发送", r.get("ok") is False and "同名会话" in r.get("why", ""), str(r))
            page.close()

            # 11) 登录失效（扫码二维码出现）
            page = new_page(browser, base, "?login=1")
            t0 = time.time()
            res = api(page, "collectContacts", {"maxRounds": 5})
            check("登录失效时同步快速失败", res.get("ok") is False and res.get("needLogin") is True, f"{time.time()-t0:.1f}s {res.get('error')}")
            r = api(page, "sendTo", {"name": "小满", "message": "登录失效测试"})
            check("登录失效时发送拦截", r.get("ok") is False and "登录态" in r.get("why", ""), str(r))
            page.close()

            # 12) 纯探测
            page = new_page(browser, base)
            pr = api(page, "probe")
            check("probe 返回登录/结构状态", pr.get("login", {}).get("needLogin") is False and pr.get("diag", {}).get("hasInput") is True and pr.get("diag", {}).get("rows", 0) > 0, json.dumps(pr, ensure_ascii=False)[:200])
            page.close()
        finally:
            browser.close()
            srv.shutdown()

    failed = [r for r in RESULTS if not r[1]]
    print(f"\nTOTAL {len(RESULTS)}  PASS {len(RESULTS) - len(failed)}  FAIL {len(failed)}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
