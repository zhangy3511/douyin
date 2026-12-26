/*
 * StreakKeeper 共享页面自动化引擎（Android WebView / iOS WKWebView 共用）
 *
 * 逻辑移植自 douyin-cloud-streak（MIT，Yuriz132）的 core/automation.py：
 *   - 从抖音网页私信页 /chat 的左侧虚拟会话列表提取联系人（昵称、火花天数、头像）
 *   - 点击会话并校验右侧会话头确实切换到目标好友，避免错发
 *   - 输入发送并综合「服务端回执 / 输入框状态 / 新气泡」判定是否真的发出
 *   - 登录态失效、限流/安全验证提示尽早短路
 *
 * 与原生桥（两套都支持）：
 *   原生 → JS：window.__sk.invoke(id, method, argsJsonString)
 *   JS → 原生：window.webkit.messageHandlers.skBridge.postMessage(json)  （iOS）
 *               window.SkNative.onResult(id, json)                        （Android）
 * 结果统一为 { id, ok, data, error } 的 JSON 字符串。
 *
 * 测试：直接调用 window.__sk.api.*（见 tools/test_automation.py）。
 */
(function () {
  'use strict';
  // 让 WKWebView / WebView 的 CSS 视口固定为桌面宽度 1280，确保与云端 Playwright 的桌面布局一致
  try {
    if (document.documentElement) {
      var vp = document.querySelector('meta[name="viewport"]');
      if (!vp) {
        vp = document.createElement('meta');
        vp.setAttribute('name', 'viewport');
        document.documentElement.appendChild(vp);
      }
      if (vp.getAttribute('content') !== 'width=1280') vp.setAttribute('content', 'width=1280');
    }
  } catch (e) {}
  if (window.__sk && window.__sk.version) return;

  var VERSION = '1.0.0';
  var CHAT_URL = 'https://www.douyin.com/chat';
  var LOGIN_TEXTS = ['扫码登录', '验证码登录', '登录后查看', '登录后即可'];
  var RATE_LIMIT_KEYWORDS = [
    '操作频繁', '操作太频繁', '发送过于频繁', '请稍后再试', '稍后再试', '请稍后',
    '安全验证', '滑动验证', '验证码', '验证中心', '人机验证', '网络异常', '请勿频繁'
  ];
  // 只保留语义明确无害的文案；绝不盲点「确定/确认/关闭」（同样出现在退出登录、删除会话等危险确认框上）
  var DISMISS_TEXTS = ['我知道了', '知道了', '稍后再说', '不再提示'];
  var DISMISS_SELECTORS = [
    '.semi-modal-close', 'button[aria-label="Close"]', 'button[aria-label="关闭"]',
    '[class*="close-icon"]', '[class*="modalClose"]', '[class*="dialog-close"]'
  ];
  var ROW_SELECTOR = '[class*="conversationConversationItemwrapper"]';
  var TITLE_SELECTOR = '.conversationConversationItemtitle, [class*="Itemtitle"] .conversationConversationItemtitle';

  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  function norm(s) { return String(s == null ? '' : s).replace(/\u00a0/g, ' ').replace(/\u200b/g, '').replace(/\s+/g, ' ').trim(); }
  function nowMs() { return Date.now(); }
  function log(level, msg) {
    try {
      if (window.__skLog) window.__skLog(String(level) + ': ' + String(msg));
    } catch (e) {}
  }

  // ───────────────────────── 页面状态工具 ─────────────────────────

  function isVisible(el) {
    if (!el || !el.getBoundingClientRect) return false;
    try {
      var r = el.getBoundingClientRect();
      if (r.width <= 0 || r.height <= 0) return false;
      var cs = window.getComputedStyle(el);
      if (!cs || cs.display === 'none' || cs.visibility === 'hidden' || cs.opacity === '0') return false;
      return true;
    } catch (e) { return false; }
  }

  function bodyText() {
    try { return document.body ? (document.body.innerText || '') : ''; } catch (e) { return ''; }
  }

  function qsa(sel, root) {
    try { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); } catch (e) { return []; }
  }

  /** 返回文本节点内容归一化后与 text 全等的可见父元素（不区分大小写不适用：昵称/文案区分）。 */
  function elementsWithExactText(text, root) {
    var target = norm(text);
    var out = [];
    if (!target || !root) return out;
    try {
      var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
      var n;
      while ((n = walker.nextNode())) {
        var p = n.parentElement;
        if (!p) continue;
        if (/^(SCRIPT|STYLE|NOSCRIPT|TEXTAREA|OPTION)$/.test(p.tagName)) continue;
        if (norm(n.nodeValue) !== target) continue;
        if (!isVisible(p)) continue;
        out.push(p);
      }
    } catch (e) {}
    return out;
  }

  function clickElement(el) {
    if (!el) return false;
    try { el.scrollIntoView({ block: 'center', inline: 'nearest' }); } catch (e) {}
    var r = null;
    try { r = el.getBoundingClientRect(); } catch (e) {}
    var x = r ? r.left + r.width / 2 : 0;
    var y = r ? r.top + r.height / 2 : 0;
    var base = { bubbles: true, cancelable: true, view: window, clientX: x, clientY: y, button: 0 };
    function fire(type, Ctor) {
      try {
        var opts = Object.assign({}, base);
        if (type.indexOf('pointer') === 0) { opts.pointerType = 'mouse'; opts.isPrimary = true; opts.pointerId = 1; }
        el.dispatchEvent(new Ctor(type, opts));
      } catch (e) {}
    }
    fire('pointerover', window.PointerEvent || window.MouseEvent);
    fire('mouseover', window.MouseEvent || window.PointerEvent);
    fire('pointerdown', window.PointerEvent || window.MouseEvent);
    fire('mousedown', window.MouseEvent || window.PointerEvent);
    fire('pointerup', window.PointerEvent || window.MouseEvent);
    fire('mouseup', window.MouseEvent || window.PointerEvent);
    try { el.click(); } catch (e) {}
    return true;
  }

  // ───────────────────────── 登录 / 弹窗 / 限流 ─────────────────────────

  function scanLogin() {
    try {
      var href = String(location.href || '');
      if (/\/login|passport|passport\.douyin/i.test(href)) {
        return { needLogin: true, reason: '页面已跳转到登录页' };
      }
      var qr = document.querySelector('#animate_qrcode_container');
      if (qr && isVisible(qr)) {
        // 会话页偶尔有隐藏的二维码占位；仅在附近有「扫码登录」文案或页面无会话列表时判定
        var t = bodyText();
        if (t.indexOf('扫码登录') >= 0 || t.indexOf('二维码') >= 0 || qsa(ROW_SELECTOR).length === 0) {
          return { needLogin: true, reason: '页面出现扫码登录二维码，登录态已过期' };
        }
      }
      var text = bodyText();
      for (var i = 0; i < LOGIN_TEXTS.length; i++) {
        if (text.indexOf(LOGIN_TEXTS[i]) >= 0) {
          return { needLogin: true, reason: '页面出现登录提示「' + LOGIN_TEXTS[i] + '」' };
        }
      }
    } catch (e) {}
    return { needLogin: false, reason: '' };
  }

  /** 高频调用的轻量检测：只看二维码/登录文案，不读 Cookie（Cookie 由原生侧检查）。 */
  function quickLoggedOut() {
    return scanLogin().needLogin;
  }

  function dismissDialogs() {
    var dismissed = false;
    for (var i = 0; i < DISMISS_TEXTS.length; i++) {
      var els = elementsWithExactText(DISMISS_TEXTS[i], document.body);
      if (els.length) {
        clickElement(els[0]);
        dismissed = true;
      }
    }
    for (var j = 0; j < DISMISS_SELECTORS.length; j++) {
      var list = qsa(DISMISS_SELECTORS[j]);
      for (var k = 0; k < Math.min(list.length, 2); k++) {
        if (isVisible(list[k])) {
          // 关闭图标必须是可点击的小元素，避免误点全屏容器
          var r = list[k].getBoundingClientRect();
          if (r.width <= 80 && r.height <= 80) {
            clickElement(list[k]);
            dismissed = true;
            break;
          }
        }
      }
    }
    return dismissed;
  }

  function detectRateLimit() {
    try {
      var text = bodyText();
      for (var i = 0; i < RATE_LIMIT_KEYWORDS.length; i++) {
        if (text.indexOf(RATE_LIMIT_KEYWORDS[i]) >= 0) return RATE_LIMIT_KEYWORDS[i];
      }
    } catch (e) {}
    return '';
  }

  // ───────────────────────── 网络回执监听 ─────────────────────────

  // 监听抖音私信底层发送接口的响应，提取官方投递收据（status_code）。
  var receipts = [];
  // 兼容真实接口路径：/v1/message/send、/imapi/v1/message/send、/aweme/v1/web/im/message/send 等
  var SEND_PATH_RE = /(?:^|\/)(?:imapi\d*\/)?(?:v1\/)?(?:web\/im\/|im\/)?(?:message\/send|send_message)\/?$/i;

  function isSendUrl(url) {
    try {
      var u = new URL(String(url || ''), location.href);
      return SEND_PATH_RE.test(u.pathname || '');
    } catch (e) { return false; }
  }

  function recordReceipt(url, text) {
    try {
      if (!isSendUrl(url)) return;
      var data = JSON.parse(text);
      if (!data || typeof data !== 'object') return;
      if (data.status_code === undefined || data.status_code === null) return;
      var nested = (data.data && typeof data.data === 'object') ? data.data : {};
      receipts.push({
        status_code: Number(data.status_code),
        server_message_id: String(nested.server_message_id || nested.message_id || ''),
        status_msg: String(data.status_msg || data.message || 'ok'),
        t: nowMs()
      });
      if (receipts.length > 20) receipts.shift();
    } catch (e) {}
  }

  function installNetworkHook() {
    if (window.__skHooked) return;
    window.__skHooked = true;
    try {
      var origFetch = window.fetch;
      if (typeof origFetch === 'function') {
        window.fetch = function () {
          var args = arguments;
          var url = '';
          try { url = (typeof args[0] === 'string') ? args[0] : (args[0] && args[0].url) || ''; } catch (e) {}
          return origFetch.apply(this, args).then(function (resp) {
            try {
              if (resp && isSendUrl(url || resp.url)) {
                resp.clone().text().then(function (t) { recordReceipt(url || resp.url, t); }).catch(function () {});
              }
            } catch (e) {}
            return resp;
          });
        };
      }
    } catch (e) {}
    try {
      var XP = window.XMLHttpRequest && window.XMLHttpRequest.prototype;
      if (XP) {
        var origOpen = XP.open;
        var origSend = XP.send;
        XP.open = function (method, url) {
          try { this.__skUrl = url; } catch (e) {}
          return origOpen.apply(this, arguments);
        };
        XP.send = function () {
          var xhr = this;
          try {
            xhr.addEventListener('load', function () {
              try {
                var u = xhr.responseURL || xhr.__skUrl || '';
                if (isSendUrl(u)) recordReceipt(u, xhr.responseText);
              } catch (e) {}
            });
          } catch (e) {}
          return origSend.apply(this, arguments);
        };
      }
    } catch (e) {}
  }
  installNetworkHook();

  function clearReceipts() { receipts.length = 0; }

  function popReceipt(sinceMs, withinMs) {
    var limit = withinMs || 15000;
    for (var i = receipts.length - 1; i >= 0; i--) {
      var rec = receipts[i];
      if (rec.t >= sinceMs && nowMs() - rec.t <= limit) {
        receipts.splice(i, 1);
        return rec;
      }
    }
    return null;
  }

  function receiptVerdict(rec) {
    if (!rec) return null;
    var code = rec.status_code;
    if (code === 0) {
      return { ok: true, why: rec.server_message_id ? ('ok (msg_id: ' + rec.server_message_id + ')') : 'ok' };
    }
    if (code === 1) return { ok: false, why: '发送失败：对方不在单聊会话中或已被解散' };
    if (code === 3) return { ok: false, why: '发送失败：文案触发抖音安全审核拦截 (' + rec.status_msg + ')' };
    if (code === 5) return { ok: false, why: '发送失败：已被对方拉黑或对方已注销' };
    return { ok: false, why: '发送失败：服务端返回错误 ' + code + ' (' + rec.status_msg + ')' };
  }

  // ───────────────────────── 会话列表提取 ─────────────────────────

  function cleanName(el) {
    var direct = '';
    try {
      el.childNodes.forEach(function (n) { if (n.nodeType === 3) direct += n.textContent; });
    } catch (e) {}
    var name = direct.trim();
    if (!name) {
      try {
        var clone = el.cloneNode(true);
        qsa('[class*="TagNextToTitle"], [class*="timeStr"], [class*="streak"], [class*="Streak"], [class*="badge"]', clone)
          .forEach(function (x) { x.remove(); });
        name = (clone.textContent || '').trim();
      } catch (e) { name = ''; }
    }
    return norm(name);
  }

  function extractOneRow(row) {
    try {
      var rect = row.getBoundingClientRect();
      if (rect.height < 24 || rect.width < 80) return null;
      var finalName = '';
      var titleEl = row.querySelector('.conversationConversationItemtitle');
      var wrap = titleEl ? null : row.querySelector('[class*="Itemtitle"]');
      if (!titleEl && wrap) titleEl = wrap.querySelector('.conversationConversationItemtitle');
      if (titleEl) {
        finalName = cleanName(titleEl);
      } else if (wrap) {
        var c2 = wrap.cloneNode(true);
        qsa('[class*="TagNextToTitle"], [class*="timeStr"], [class*="streak"], [class*="Streak"], [class*="badge"]', c2)
          .forEach(function (x) { x.remove(); });
        finalName = norm(c2.textContent || '');
      }
      if (!finalName) return null;
      if (/^\d+$/.test(finalName)) return null;
      if (/^\d{1,2}:\d{2}$/.test(finalName)) return null;
      if (finalName === '消息' || finalName === '私信' || finalName === '朋友私信' || finalName === '通知') return null;
      if (finalName.length > 40) return null;

      // 火花天数：多级兜底（精确类名 → 模糊 treak → className 正则 → 整行 "N天" → 火焰符号 → 火焰图标）
      var pickDigits = function (el) {
        if (!el) return '';
        var m = (el.textContent || '').match(/(\d{1,4})\s*天/);
        return m ? m[1] : '';
      };
      var st = row.querySelector('[class*="commonStreaknormalText"]');
      if (!st) st = row.querySelector('[class*="treak"]');
      if (!st) {
        var all = row.querySelectorAll('[class]');
        for (var i = 0; i < all.length; i++) {
          var cn = typeof all[i].className === 'string' ? all[i].className : '';
          if (/streak/i.test(cn)) { st = all[i]; break; }
        }
      }
      var streak = pickDigits(st);
      if (!streak) {
        var m = (row.textContent || '').match(/(\d{1,4})\s*天(?!前)/);
        if (m) streak = m[1];
      }
      if (!streak) {
        var m2 = (row.textContent || '').match(/[🔥⚡]\s*(\d{1,4})(?:\s*天)?(?!\d)/);
        if (m2) streak = m2[1];
      }
      if (!streak) {
        var fire = row.querySelector('svg[class*="fire"], svg[class*="flame"], [class*="fire"] svg, [class*="flame"] svg');
        if (fire) {
          var node = fire.parentElement;
          for (var k = 0; node && k < 3; k++, node = node.parentElement) {
            var mm = (node.textContent || '').match(/(\d{1,4})\s*天/);
            if (mm) { streak = mm[1]; break; }
          }
          if (!streak) {
            node = fire.parentElement;
            for (var k2 = 0; node && k2 < 3; k2++, node = node.parentElement) {
              var txt = (node.textContent || '').replace(/\s+/g, '');
              var m3 = txt.match(/^(\d{1,4})(?:天)?$/);
              if (m3) { streak = m3[1]; break; }
            }
          }
        }
      }

      var avatar = '';
      try {
        var avImg = row.querySelector('img');
        if (avImg) {
          var asrc = avImg.getAttribute('src') || avImg.src || '';
          if (asrc.indexOf('//') === 0) asrc = 'https:' + asrc;
          if (asrc.indexOf('flame_icon') < 0) avatar = asrc;
        }
      } catch (e) {}

      return { name: finalName, streak: streak ? Number(streak) || 0 : 0, avatar: avatar };
    } catch (e) { return null; }
  }

  function listScroller() {
    try {
      var cand = document.querySelector(
        '.conversationConversationListwrapper, [class*="conversationList"], [class*="chatList"], [class*="ContactList"], [class*="contactList"]'
      );
      if (cand && cand.scrollHeight > cand.clientHeight) return cand;
      var all = Array.prototype.slice.call(document.querySelectorAll('div')).filter(function (x) {
        if (x.scrollHeight <= x.clientHeight + 100 || x.clientHeight <= 200) return false;
        var r = x.getBoundingClientRect();
        return r.left < 400 && r.width > 100;
      });
      return all.length ? all[0] : null;
    } catch (e) { return null; }
  }

  function scrollList(step) {
    var el = listScroller();
    if (!el) return { moved: false, atBottom: true, scrollTop: 0 };
    var before = el.scrollTop || 0;
    if (step < 0) {
      el.scrollTop = 0;
    } else {
      el.scrollTop = Math.min(el.scrollHeight, before + step);
    }
    try { el.dispatchEvent(new Event('scroll', { bubbles: true })); } catch (e) {}
    var after = el.scrollTop || 0;
    return {
      moved: after !== before,
      atBottom: after + el.clientHeight >= el.scrollHeight - 8,
      scrollTop: after
    };
  }

  function extractRows() {
    var out = [];
    var seen = {};
    var rows = qsa(ROW_SELECTOR);
    for (var i = 0; i < rows.length; i++) {
      var item = extractOneRow(rows[i]);
      if (!item || seen[item.name]) continue;
      seen[item.name] = true;
      out.push(item);
    }
    var atBottom = false;
    var scrollTop = 0;
    try {
      var el = listScroller();
      if (el) {
        scrollTop = el.scrollTop || 0;
        atBottom = el.scrollTop + el.clientHeight >= el.scrollHeight - 8;
      } else {
        atBottom = out.length > 0;
      }
    } catch (e) { atBottom = true; }
    return { items: out, atBottom: atBottom, scrollTop: scrollTop, hasList: rows.length > 0 };
  }

  // ───────────────────────── 诊断 ─────────────────────────

  function pageDiag() {
    var out = { url: '', title: '', body: '', counts: {}, classes: [], rows: 0 };
    try {
      out.url = String(location.href || '');
      out.title = String(document.title || '');
      out.body = bodyText().slice(0, 240);
      out.rows = qsa(ROW_SELECTOR).length;
      out.hasInput = !!findInputBox();
      out.scroller = !!listScroller();
    } catch (e) {}
    return out;
  }

  // ───────────────────────── 定位 / 打开会话 ─────────────────────────

  function countTitleMatches(name) {
    var target = norm(name);
    var count = 0;
    var titles = qsa(TITLE_SELECTOR);
    for (var i = 0; i < Math.min(titles.length, 200); i++) {
      var el = titles[i];
      if (cleanName(el) !== target) continue;
      var r = el.getBoundingClientRect();
      if (r && r.width > 0 && r.left < 400) count++;
    }
    return count;
  }

  function findListRow(name) {
    var target = norm(name);
    var rows = qsa(ROW_SELECTOR);
    for (var i = 0; i < rows.length; i++) {
      var item = extractOneRow(rows[i]);
      if (item && item.name === target) return rows[i];
    }
    // 兜底：左侧区域文本全等的元素，向上找可点击祖先
    var cands = elementsWithExactText(target, document.body).filter(function (el) {
      var r = el.getBoundingClientRect();
      return r.left < 400 && r.top < 900;
    });
    if (cands.length) {
      var el = cands[0];
      for (var k = 0; k < 6 && el && el.parentElement; k++) {
        if (el.matches && el.matches(ROW_SELECTOR)) return el;
        el = el.parentElement;
      }
      return cands[0];
    }
    return null;
  }

  function verifyInConversation(name) {
    var target = norm(name);
    var cands = elementsWithExactText(target, document.body);
    for (var i = 0; i < cands.length; i++) {
      var r = cands[i].getBoundingClientRect();
      // 右侧会话顶部标题区域：x>300 且 y<100（桌面布局 1280 视口）
      if (r.left > 300 && r.top < 100) {
        return true;
      }
    }
    return false;
  }

  function findSearchBox() {
    var cands = [];
    var inputs = qsa('input, textarea');
    for (var i = 0; i < inputs.length; i++) {
      var el = inputs[i];
      var ph = (el.getAttribute('placeholder') || '') + ' ' + (el.getAttribute('aria-label') || '');
      if (ph.indexOf('搜索') >= 0) cands.push(el);
    }
    for (var j = 0; j < cands.length; j++) {
      var r = cands[j].getBoundingClientRect();
      if (isVisible(cands[j]) && r.left < 400) return cands[j];
    }
    return null;
  }

  function setNativeInputValue(el, value) {
    try { el.focus(); } catch (e) {}
    try {
      var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
      var desc = Object.getOwnPropertyDescriptor(proto, 'value');
      if (desc && desc.set) desc.set.call(el, value); else el.value = value;
    } catch (e) { try { el.value = value; } catch (e2) {} }
    try { el.dispatchEvent(new Event('input', { bubbles: true })); } catch (e) {}
    try { el.dispatchEvent(new Event('change', { bubbles: true })); } catch (e) {}
  }

  async function searchAndOpen(name) {
    try {
      log('info', 'searchAndOpen start: ' + name);
      var box = findSearchBox();
      log('info', 'search box: ' + (box ? (box.id || box.className || 'found') : 'none'));
      if (!box) return false;
      clickElement(box);
      await sleep(350);
      setNativeInputValue(box, norm(name));
      await sleep(3500);
      var btn = null;
      var clickables = qsa('button, [role="button"], div, span, a');
      for (var i = 0; i < clickables.length; i++) {
        var el = clickables[i];
        var txt = norm(el.innerText || el.textContent || '');
        if (txt === '发消息' && el.children.length <= 2 && isVisible(el)) { btn = el; break; }
      }
      if (btn) {
        log('info', 'search click 发消息');
        clickElement(btn);
        await sleep(3000);
        return true;
      }
      var cands = elementsWithExactText(norm(name), document.body).filter(function (x) {
        var r = x.getBoundingClientRect();
        return r.left < 420 && (x.innerText || '').indexOf('搜') < 0;
      });
      if (!cands.length) return false;
      clickElement(cands[0]);
      await sleep(2200);
      // 点击搜索结果后可能还要再点一次「发消息」
      var again = null;
      var c2 = qsa('button, [role="button"], div, span, a');
      for (var j = 0; j < c2.length; j++) {
        if (norm(c2[j].innerText || c2[j].textContent || '') === '发消息' && c2[j].children.length <= 2 && isVisible(c2[j])) {
          again = c2[j]; break;
        }
      }
      if (again) { clickElement(again); await sleep(2500); }
      return true;
    } catch (e) {
      log('warn', '搜索打开失败: ' + e);
      return false;
    }
  }

  async function locateContact(name) {
    log('info', 'locate start: ' + name);
    var dup = countTitleMatches(name);
    if (dup > 1) {
      return { ok: false, why: '聊天列表存在 ' + dup + ' 个同名会话「' + name + '」，为避免错发已跳过，请先在抖音内备注区分。' };
    }
    // 找人前把虚拟列表滚回顶部
    scrollList(-1);
    await sleep(450);
    var clickTries = 0;
    for (var attempt = 0; attempt < 70; attempt++) {
      if (attempt % 5 === 0) {
        if (quickLoggedOut()) {
          return { ok: false, needLogin: true, why: '登录态已过期（页面出现扫码登录弹窗），请重新扫码后再发送' };
        }
        dismissDialogs();
      }
      var row = findListRow(name);
      // 同一行最多尝试两次点击；若点击后会话没切换，继续滚动寻找，避免被 scrollIntoView 反复拉回同一位置
      if (row && clickTries < 2) {
        clickTries++;
        clickElement(row);
        await sleep(1900 + Math.floor(Math.random() * 700));
        if (verifyInConversation(name)) return { ok: true, why: 'ok' };
        // 再试一次点击标题节点（部分版本只有标题响应点击）
        var titleEl = row.querySelector ? row.querySelector('.conversationConversationItemtitle') : null;
        if (titleEl) {
          clickElement(titleEl);
          await sleep(1500);
          if (verifyInConversation(name)) return { ok: true, why: 'ok' };
        }
      }
      var moved = scrollList(420);
      if (attempt < 3 || attempt % 10 === 0) log('info', 'locate attempt ' + attempt + ' moved=' + moved.moved + ' top=' + moved.scrollTop + ' atBottom=' + moved.atBottom + ' row=' + !!row);
      if (!moved.moved) { log('info', 'locate reached bottom at attempt ' + attempt); break; }
      await sleep(360);
    }
    log('info', 'locate list miss, search fallback');
    if (await searchAndOpen(name)) {
      log('info', 'search opened, verifying');
      await sleep(1200);
      if (verifyInConversation(name)) return { ok: true, why: 'ok(search)' };
    }
    return { ok: false, why: '未能切换到该好友会话（名字不在聊天列表，或页面结构变化）' };
  }

  // ───────────────────────── 输入与发送 ─────────────────────────

  function findInputBox() {
    var boxes = qsa('div[contenteditable="true"]');
    for (var i = 0; i < boxes.length; i++) {
      if (isVisible(boxes[i])) return boxes[i];
    }
    // 兜底：聊天区的 textarea
    var tas = qsa('textarea');
    for (var j = 0; j < tas.length; j++) {
      var r = tas[j].getBoundingClientRect();
      if (isVisible(tas[j]) && r.left > 300) return tas[j];
    }
    return null;
  }

  function inputTextOf(el) {
    if (!el) return '';
    try {
      if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') return String(el.value || '');
      return String(el.innerText || el.textContent || '');
    } catch (e) { return ''; }
  }

  function clearInput(el) {
    try {
      el.focus();
      if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
        setNativeInputValue(el, '');
      } else {
        try {
          var range = document.createRange();
          range.selectNodeContents(el);
          var sel = window.getSelection();
          sel.removeAllRanges();
          sel.addRange(range);
          document.execCommand('delete', false);
        } catch (e) {}
        if (norm(inputTextOf(el)) !== '') {
          // 兜底：清空节点并通知受控组件
          el.textContent = '';
          try { el.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'deleteContentBackward' })); } catch (e) {}
        }
      }
    } catch (e) {}
  }

  function insertText(el, msg) {
    try {
      el.focus();
      if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
        setNativeInputValue(el, msg);
      } else {
        var ok = false;
        try { ok = document.execCommand('insertText', false, msg); } catch (e) {}
        if (!ok || norm(inputTextOf(el)).indexOf(norm(msg)) < 0) {
          if (norm(inputTextOf(el)).indexOf(norm(msg)) < 0) {
            el.textContent = msg;
            try { el.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: msg })); } catch (e) {}
          }
        }
      }
    } catch (e) {}
    return norm(inputTextOf(el)).indexOf(norm(msg)) >= 0;
  }

  function pressEnter(el) {
    try {
      el.focus();
      ['keydown', 'keypress', 'keyup'].forEach(function (type) {
        var ev = new KeyboardEvent(type, {
          key: 'Enter', code: 'Enter', keyCode: 13, which: 13, charCode: 13,
          bubbles: true, cancelable: true
        });
        try { el.dispatchEvent(ev); } catch (e) {}
      });
    } catch (e) {}
  }

  function findSendButton(input) {
    var node = input;
    for (var depth = 0; depth < 6 && node; depth++, node = node.parentElement) {
      var cands = qsa('button, [role="button"], [aria-label]', node);
      for (var i = cands.length - 1; i >= 0; i--) {
        var el = cands[i];
        if (!isVisible(el)) continue;
        var label = norm((el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('title') || '') + ' ' + (el.innerText || ''));
        var cls = typeof el.className === 'string' ? el.className : '';
        if (label === '发送' || label === 'Send' || /send/i.test(cls)) return el;
      }
    }
    return null;
  }

  function countMsgBubble(msg, inputTop) {
    var n = 0;
    var cands = elementsWithExactText(msg, document.body);
    for (var i = 0; i < cands.length; i++) {
      var r = cands[i].getBoundingClientRect();
      if (r.left > 300 && r.top > 40 && r.top < inputTop - 6) n++;
    }
    return n;
  }

  async function settleSend(inputRef, msg, bubbleBefore, sinceMs, waitMs) {
    var deadline = nowMs() + waitMs;
    var cleared = false;
    while (nowMs() < deadline) {
      await sleep(350);
      var rec = popReceipt(sinceMs, 15000);
      if (rec) {
        var v = receiptVerdict(rec);
        return { ok: v.ok, why: v.why, receipt: rec };
      }
      var cur = (inputRef && inputRef.isConnected) ? inputRef : findInputBox();
      if (cur && norm(inputTextOf(cur)).indexOf(norm(msg)) < 0) cleared = true;
      if (detectRateLimit()) {
        return { ok: false, rateLimited: true, why: '检测到验证/限流提示：' + detectRateLimit() };
      }
    }
    // 给回执一点宽限时间
    var graceEnd = nowMs() + 1600;
    while (nowMs() < graceEnd) {
      await sleep(300);
      var rec2 = popReceipt(sinceMs, 15000);
      if (rec2) {
        var v2 = receiptVerdict(rec2);
        return { ok: v2.ok, why: v2.why, receipt: rec2 };
      }
    }
    if (cleared) {
      var cur2 = findInputBox();
      var top = 9999;
      try { if (cur2) top = cur2.getBoundingClientRect().top || 9999; } catch (e) {}
      var after = countMsgBubble(msg, top);
      if (after > bubbleBefore) {
        return { ok: true, why: 'ok(无回执,已核实新气泡)' };
      }
      return {
        ok: false,
        why: '无服务端回执且会话中未核实到新消息，判定未发出（常见原因：登录态已被服务端作废，请重新扫码登录）'
      };
    }
    return { ok: false, why: '发送后输入框未清空，消息可能未发出' };
  }

  async function typeAndSendOnce(msg, waitMs) {
    var input = findInputBox();
    if (!input) return { ok: false, why: '找不到聊天输入框', stage: 'input' };
    var inputTop = 9999;
    try { inputTop = input.getBoundingClientRect().top || 9999; } catch (e) {}
    var bubbleBefore = countMsgBubble(msg, inputTop);
    clearReceipts();
    clearInput(input);
    await sleep(250);
    if (!insertText(input, msg)) return { ok: false, why: '文字未能输入到输入框', stage: 'type' };
    await sleep(450);
    pressEnter(input);
    var since = nowMs();
    var res = await settleSend(input, msg, bubbleBefore, since, waitMs || 8000);
    if (!res.ok && !res.rateLimited) {
      // Enter 未生效时尝试点击发送按钮
      var cur = (input && input.isConnected) ? input : findInputBox();
      if (cur && norm(inputTextOf(cur)).indexOf(norm(msg)) >= 0) {
        var btn = findSendButton(cur);
        if (btn) {
          clickElement(btn);
          var res2 = await settleSend(cur, msg, bubbleBefore, since, 5000);
          if (res2.ok || res2.receipt) res = res2;
        }
      }
    }
    res.stage = res.stage || 'settle';
    return res;
  }

  async function sendMessage(msg, opts) {
    log('info', 'sendMessage: ' + String(msg).slice(0, 20));
    var text = String(msg == null ? '' : msg).trim();
    if (!text) return { ok: false, why: '消息文案为空' };
    var rl = detectRateLimit();
    if (rl) return { ok: false, rateLimited: true, why: '发送前检测到验证/限流提示：' + rl };
    var res = await typeAndSendOnce(text, (opts && opts.waitMs) || 8000);
    if (res.ok) return res;
    if (res.rateLimited) return res;
    // 复核一次（最多一次重试）；重试前再查风控
    await sleep(1800);
    var rl2 = detectRateLimit();
    if (rl2) return { ok: false, rateLimited: true, why: '重试时检测到验证/限流提示：' + rl2 };
    var res2 = await typeAndSendOnce(text, 6500);
    return res2;
  }

  async function sendTo(name, msg, opts) {
    var target = norm(name);
    if (!target) return { ok: false, why: '好友昵称为空' };
    dismissDialogs();
    var rl = detectRateLimit();
    if (rl) return { ok: false, rateLimited: true, why: '检测到「操作频繁 / 安全验证」提示：' + rl };
    var open = await locateContact(target);
    if (!open.ok) return open;
    var rl2 = detectRateLimit();
    if (rl2) return { ok: false, rateLimited: true, why: '检测到「操作频繁 / 安全验证」提示：' + rl2 };
    var res = await sendMessage(msg, opts || {});
    return {
      ok: !!res.ok,
      why: res.why || (res.ok ? 'ok' : '未知原因'),
      receipt: res.receipt || null,
      rateLimited: !!res.rateLimited,
      stage: res.stage || 'send'
    };
  }

  // ───────────────────────── 联系人同步 ─────────────────────────

  async function waitForRows(timeoutMs) {
    var deadline = nowMs() + (timeoutMs || 25000);
    while (nowMs() < deadline) {
      if (quickLoggedOut()) return false;
      if (qsa(ROW_SELECTOR).length > 0) return true;
      // 骨架屏/空列表提示：继续等到超时
      await sleep(500);
    }
    return qsa(ROW_SELECTOR).length > 0;
  }

  async function collectContacts(opts) {
    opts = opts || {};
    var maxRounds = opts.maxRounds || 80;
    var ready = await waitForRows(opts.waitMs || 25000);
    var login = scanLogin();
    if (login.needLogin) {
      return { ok: false, needLogin: true, error: login.reason, items: [], diag: pageDiag() };
    }
    if (!ready) {
      return { ok: false, error: '会话列表未渲染（可能登录态已过期、页面未加载完或抖音改版）', items: [], diag: pageDiag() };
    }
    dismissDialogs();
    scrollList(-1);
    await sleep(500);

    var out = [];
    var seen = {};
    var stable = 0;
    for (var round = 0; round < maxRounds; round++) {
      if (round % 5 === 4) {
        if (quickLoggedOut()) {
          return { ok: out.length > 0, needLogin: true, error: '同步中途登录态失效，已返回部分好友', items: out, diag: pageDiag() };
        }
        dismissDialogs();
      }
      var res = extractRows();
      var added = 0;
      for (var i = 0; i < res.items.length; i++) {
        var it = res.items[i];
        if (!seen[it.name]) {
          seen[it.name] = true;
          out.push(it);
          added++;
        }
      }
      stable = added ? 0 : stable + 1;
      if (res.atBottom) break;
      if (stable >= 5) break;
      var r = scrollList(650);
      await sleep(330);
      if (!r.moved) {
        await sleep(450);
        var r2 = scrollList(260);
        if (!r2.moved) break;
        await sleep(300);
      }
    }
    if (!out.length) {
      return { ok: false, error: '未读取到任何会话（会话列表为空，或抖音页面结构变化）', items: [], diag: pageDiag() };
    }
    return { ok: true, items: out, error: '', needLogin: false, diag: pageDiag() };
  }

  // ───────────────────────── 原生桥 ─────────────────────────

  function deliver(id, payload) {
    payload = payload || {};
    var envelope = JSON.stringify({
      id: String(id),
      ok: !!payload.ok,
      data: payload.data === undefined ? null : payload.data,
      error: payload.error || ''
    });
    try {
      if (window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.skBridge) {
        window.webkit.messageHandlers.skBridge.postMessage(envelope);
      } else if (window.SkNative && typeof window.SkNative.onResult === 'function') {
        window.SkNative.onResult(String(id), envelope);
      }
    } catch (e) {}
  }

  var API = {
    collectContacts: collectContacts,
    sendTo: function (a) { return sendTo(a.name, a.message, a); },
    sendMessage: function (a) { return sendMessage(a.message, a); },
    probe: async function () {
      await sleep(10);
      return { version: VERSION, url: String(location.href || ''), login: scanLogin(), rateLimit: detectRateLimit(), diag: pageDiag() };
    },
    diagnose: async function () { await sleep(10); return pageDiag(); },
    dismiss: async function () { await sleep(10); return { dismissed: dismissDialogs() }; },
    reloadChat: async function () {
      try { location.href = CHAT_URL; } catch (e) {}
      return { reloading: true };
    },
    ping: async function () { await sleep(1); return { pong: true, version: VERSION }; }
  };

  async function invoke(id, method, argsJson) {
    try {
      var fn = API[method];
      if (typeof fn !== 'function') throw new Error('unknown method: ' + method);
      var args = {};
      try { args = argsJson ? JSON.parse(argsJson) : {}; } catch (e) { args = {}; }
      var data = await fn(args);
      deliver(id, { ok: true, data: data });
    } catch (e) {
      deliver(id, { ok: false, error: String((e && e.message) || e), data: null });
    }
  }

  window.__sk = { version: VERSION, invoke: invoke, api: API, chatUrl: CHAT_URL };
  window.__skReady = true;
  log('info', 'StreakKeeper automation ' + VERSION + ' loaded @ ' + location.href);
})();
