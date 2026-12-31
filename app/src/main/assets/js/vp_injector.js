(function () {
    "use strict";

    if (window.__vpInjected) {
        return;
    }
    window.__vpInjected = true;

    var CJK_REGEX = /[\u4e00-\u9fff\u3400-\u4dbf\uf900-\ufaff]/;
    var CJK_PUNCT_REGEX = /[\u3000-\u303F\uFF01-\uFF0F\uFF1A-\uFF20\uFF3B-\uFF40\uFF5B-\uFF65\u2018-\u201F\u2026\u2014]/;
    var WORD_START_REGEX = /^[A-Za-z0-9\u00C0-\u024F\u1E00-\u1EFF\u4e00-\u9fff\u3400-\u4dbf\uf900-\ufaff]/;
    var WORD_END_REGEX = /[A-Za-z0-9\u00C0-\u024F\u1E00-\u1EFF\u4e00-\u9fff\u3400-\u4dbf\uf900-\ufaff]$/;
    var CLOSING_PUNCT_START_REGEX = /^[,.;:?!)}\]]/;
    var SENT_PUNCT_END_REGEX = /[,.;:?!]$/;
    var SENT_END_CHAR_REGEX = /[.!?:。！？：…]/;

    var SKIP_TAGS = {
        SCRIPT: true,
        STYLE: true,
        NOSCRIPT: true,
        TEXTAREA: true,
        CODE: true,
        PRE: true,
        SVG: true,
        MATH: true,
        HEAD: true
    };
    var BLOCK_TAGS = {
        P: true, DIV: true, LI: true, TD: true, TH: true,
        H1: true, H2: true, H3: true, H4: true, H5: true, H6: true,
        BLOCKQUOTE: true, ARTICLE: true, SECTION: true, MAIN: true,
        HEADER: true, FOOTER: true, DD: true, DT: true, CAPTION: true,
        TR: true, UL: true, OL: true, BODY: true
    };
    var BATCH_SIZE = 60;
    var DEBOUNCE_MS = 40;
    var THEME_STYLE_ID = "__vp_theme_style";
    var ADBLOCK_STYLE_ID = "__vp_adblock_style";
    var UNLOCK_SELECT_STYLE_ID = "__vp_unlock_select_style";
    var unlockBound = false;

    var state = {
        enabled: true,
        mode: "v2",      // "v2" | "classic"
        theme: "off",    // "off" | "dark" | "sepia"
        adblock: true,
        generation: 1
    };

    var trackedNodes = new Set();
    var trackedAttrs = new Set(); // { el, attr, orig, out }
    var pendingNodes = new Set();
    var pendingMeta = false;
    var pendingTimer = null;
    var isApplying = false;
    var nextReqId = 1;
    var inflight = new Map(); // reqId -> { gen, targets: [...] }
    var origTitle = null;
    var lastOutTitle = null;
    var observer = null;
    var botCheckLatched = false;

    // Bot-check / captcha pages (Cloudflare Turnstile, 69shuba slider, reCAPTCHA):
    // converting text or applying CSS here breaks the verification widget and can
    // lock the user in retry loops, while a plain browser passes on first attempt.
    // Latch once detected and leave the page completely untouched.
    function isBotCheckPage() {
        if (botCheckLatched) return true;
        try {
            var hit = !!document.querySelector(
                '.cf-turnstile, .g-recaptcha, .h-captcha, iframe[src*="challenges.cloudflare.com"], iframe[src*="recaptcha"], iframe[src*="hcaptcha"]'
            );
            if (!hit) {
                var t = (document.title || "").toLowerCase();
                hit = t.indexOf("just a moment") >= 0 || t.indexOf("human verification") >= 0;
            }
            if (!hit) {
                // Raw HTML (not innerText): works before layout and even if a widget
                // renders late; also catches markers in attributes/scripts.
                var hay = "";
                try {
                    hay = ((document.body && document.body.innerHTML) || document.documentElement.innerHTML || "").slice(0, 12000);
                } catch (_) {}
                hit = hay.indexOf("人机身份验证") >= 0 || hay.indexOf("拖动滑块") >= 0 ||
                      hay.indexOf("Please complete human verification") >= 0 ||
                      hay.indexOf("cf-turnstile") >= 0 || hay.indexOf("g-recaptcha") >= 0;
            }
            if (hit) botCheckLatched = true;
            return hit;
        } catch (_) {
            return false;
        }
    }
    var listenerBound = false;

    function shouldSkipElement(el) {
        if (!el || el.nodeType !== 1) return true;
        var tag = el.tagName ? el.tagName.toUpperCase() : "";
        if (SKIP_TAGS[tag]) return true;
        if (el.isContentEditable) return true;
        if (el.getAttribute && el.getAttribute("data-vp-skip") === "1") return true;
        return false;
    }

    function hasCjk(str) {
        return typeof str === "string" && str.length > 0 && CJK_REGEX.test(str);
    }

    function hasConvertible(str) {
        return typeof str === "string" && str.length > 0 && (CJK_REGEX.test(str) || CJK_PUNCT_REGEX.test(str));
    }

    function applyAdblockCss(enabled) {
        state.adblock = !!enabled;
        var existing = document.getElementById(ADBLOCK_STYLE_ID);
        if (!state.adblock) {
            if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
            return;
        }
        var rule = window.__VP_SITE_RULE__ || null;
        var extra = (rule && rule.extraCss) ? ("\n" + rule.extraCss) : "";
        var baseCss = (typeof window.__VP_COSMETIC_CSS__ === "string" && window.__VP_COSMETIC_CSS__.length > 0)
            ? window.__VP_COSMETIC_CSS__
            : [
                "ins.adsbygoogle, .adsbygoogle, [id*='google_ads'], [id*='BAIDU_SSP'], [id*='cpro_'],",
                ".ad-banner, .ad-wrap, .ad_box, .adsbox, .float-ad, .fixed-ad, .pop-ad, .ad-container,",
                "[class*='advert'], [id*='ad_bottom'], [id*='ad_top'], [id*='floatAd'],",
                "iframe[src*='googlesyndication'], iframe[src*='doubleclick'], iframe[src*='pos.baidu'],",
                "iframe[src*='cpro.baidu'], iframe[src*='popads'], iframe[src*='taboola'] {",
                "  display: none !important; visibility: hidden !important; height: 0 !important; min-height: 0 !important;",
                "}"
            ].join("\n");
        var css = baseCss + extra;
        if (existing) {
            existing.textContent = css;
            return;
        }
        var style = document.createElement("style");
        style.id = ADBLOCK_STYLE_ID;
        style.textContent = css;
        var host = document.head || document.documentElement;
        if (host) host.appendChild(style);
    }

    function applyUnlockSelection() {
        var host = document.head || document.documentElement;
        if (host && !document.getElementById(UNLOCK_SELECT_STYLE_ID)) {
            var style = document.createElement("style");
            style.id = UNLOCK_SELECT_STYLE_ID;
            style.textContent = [
                "html, body, main, article, section, div, p, span, h1, h2, h3, h4, li, a, blockquote {",
                "  -webkit-user-select: text !important;",
                "  -moz-user-select: text !important;",
                "  user-select: text !important;",
                "  -webkit-touch-callout: default !important;",
                "}"
            ].join("\n");
            host.appendChild(style);
        }
        if (!unlockBound && document.addEventListener) {
            unlockBound = true;
            var stopBlock = function (e) {
                var target = e && e.target;
                var tag = target && target.tagName ? target.tagName.toUpperCase() : "";
                if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;
                if (e && typeof e.stopImmediatePropagation === "function") {
                    e.stopImmediatePropagation();
                } else if (e && typeof e.stopPropagation === "function") {
                    e.stopPropagation();
                }
            };
            document.addEventListener("selectstart", stopBlock, true);
            document.addEventListener("contextmenu", stopBlock, true);
            document.addEventListener("copy", stopBlock, true);
        }
    }

    function applyThemeCss(theme) {
        state.theme = theme || "off";
        var existing = document.getElementById(THEME_STYLE_ID);
        if (state.theme === "off") {
            // Keep explicit light color-scheme hint so UA controls and light-dark() stay dark-on-light
            var lightHintCss = ":root, html { color-scheme: light !important; }";
            if (!existing) {
                existing = document.createElement("style");
                existing.id = THEME_STYLE_ID;
                var lightHost = document.head || document.documentElement;
                if (lightHost) lightHost.appendChild(existing);
            }
            if (existing) existing.textContent = lightHintCss;
            return;
        }
        var isDark = state.theme === "dark";
        var colorScheme = isDark ? "dark" : "light";
        var bg = isDark ? "#121417" : "#f4ecd8";
        var surface = isDark ? "#1c2026" : "#e8dec4";
        var text = isDark ? "#e2e7e6" : "#2e241a";
        var link = isDark ? "#7ab8ff" : "#0d5b54";
        var border = isDark ? "#2e3440" : "#c9b99b";

        // Enforce readable text color across all text containers (including <div>) while keeping opaque surfaces on overlays/dialogs
        var css = [
            ":root, html { color-scheme: " + colorScheme + " !important; }",
            "html, body, main, article, section,",
            ".mw-page-container, .minerva-footer, .header-container, .mw-body, .content {",
            "  background-color: " + bg + " !important; color: " + text + " !important;",
            "}",
            "div, p, li, h1, h2, h3, h4, h5, h6, span, strong, b, em, i, blockquote, dd, dt, font, label, small, pre, code, figcaption {",
            "  background-color: transparent !important; color: " + text + " !important; border-color: " + border + " !important;",
            "}",
            "header, footer, nav, aside,",
            "dialog, [role='dialog'], [role='alertdialog'], .overlay, .drawer, .mwe-popups,",
            ".mw-notification, .mw-notification-area, .variant-prompt, .banner-container,",
            ".site-notice, .ambox, .mbox-small, table, th, td, .card, .box {",
            "  background-color: " + surface + " !important; color: " + text + " !important; border-color: " + border + " !important;",
            "}",
            "div[style*='position: fixed'], div[style*='position:fixed'],",
            "div[style*='position: sticky'], div[style*='position:sticky'] {",
            "  background-color: " + surface + " !important; color: " + text + " !important; border-color: " + border + " !important;",
            "}",
            "a, a * { background-color: transparent !important; color: " + link + " !important; }",
            "input, button, select, textarea { background-color: " + surface + " !important; color: " + text + " !important; border-color: " + border + " !important; }",
            "img, video, canvas, svg { filter: none !important; }"
        ].join("\n");

        if (!existing) {
            existing = document.createElement("style");
            existing.id = THEME_STYLE_ID;
            var host = document.head || document.documentElement;
            if (host) host.appendChild(existing);
        }
        if (existing) existing.textContent = css;
    }

    function getEnclosingBlock(node) {
        var cur = node.nodeType === 1 ? node : node.parentElement;
        while (cur && cur.nodeType === 1) {
            var tag = cur.tagName ? cur.tagName.toUpperCase() : "";
            if (BLOCK_TAGS[tag]) return cur;
            cur = cur.parentElement;
        }
        return document.body || document.documentElement;
    }

    function getAdjacentChar(node, direction) {
        var block = getEnclosingBlock(node);
        if (!block) return "";
        var cur = node;
        while (cur && cur !== block) {
            var sib = direction < 0 ? cur.previousSibling : cur.nextSibling;
            if (sib) {
                // Skip hidden/ignored tags
                if (sib.nodeType === 1 && shouldSkipElement(sib)) {
                    cur = sib;
                    continue;
                }
                var txt = sib.textContent || "";
                if (txt.length > 0) {
                    return direction < 0 ? txt.charAt(txt.length - 1) : txt.charAt(0);
                }
                cur = sib;
                continue;
            }
            cur = cur.parentNode;
        }
        return "";
    }

    function getPrevNonWsChar(node) {
        var block = getEnclosingBlock(node);
        if (!block) return "";
        var cur = node;
        while (cur && cur !== block) {
            var sib = cur.previousSibling;
            while (sib) {
                if (sib.nodeType === 1 && shouldSkipElement(sib)) {
                    sib = sib.previousSibling;
                    continue;
                }
                var txt = (sib.textContent || "").replace(/\s+$/, "");
                if (txt.length > 0) {
                    return txt.charAt(txt.length - 1);
                }
                sib = sib.previousSibling;
            }
            cur = cur.parentNode;
        }
        return "";
    }

    function isSentenceStartNode(node) {
        var prev = getPrevNonWsChar(node);
        if (!prev) return true;
        return SENT_END_CHAR_REGEX.test(prev);
    }

    function padInlineBoundaries(node, out) {
        if (!out || !out.length) return out;
        var res = out;
        if (!CLOSING_PUNCT_START_REGEX.test(res) && WORD_START_REGEX.test(res)) {
            var prevCh = getAdjacentChar(node, -1);
            if (prevCh && WORD_END_REGEX.test(prevCh)) {
                res = " " + res;
            }
        }
        if (WORD_END_REGEX.test(res) || SENT_PUNCT_END_REGEX.test(res)) {
            var nextCh = getAdjacentChar(node, 1);
            if (nextCh && WORD_START_REGEX.test(nextCh)) {
                res = res + " ";
            }
        }
        return res;
    }

    function bindNativeListener() {
        if (listenerBound) return true;
        if (!window.vpNative || typeof window.vpNative.postMessage !== "function") {
            return false;
        }
        window.vpNative.onmessage = function (event) {
            handleNativeMessage(event && event.data ? event.data : event);
        };
        listenerBound = true;
        return true;
    }

    function snapshotBlockOrig(node) {
        var blk = getEnclosingBlock(node);
        if (!blk || blk === document.body || blk === document.documentElement) return;
        if (blk.__vpOrigBlock && hasCjk(blk.__vpOrigBlock)) return;
        var raw = "";
        try {
            var w = document.createTreeWalker(blk, NodeFilter.SHOW_TEXT, null, false);
            var cur;
            while ((cur = w.nextNode())) {
                raw += (cur.__vpOrig !== undefined ? cur.__vpOrig : (cur.nodeValue || ""));
            }
        } catch (_) {
            raw = blk.textContent || "";
        }
        raw = raw.replace(/\s+/g, " ").trim();
        if (hasCjk(raw)) {
            blk.__vpOrigBlock = raw;
        }
    }

    function handleNativeMessage(raw) {
        var msg = raw;
        if (typeof raw === "string") {
            try {
                msg = JSON.parse(raw);
            } catch (_) {
                return;
            }
        }
        if (!msg || msg.type !== "batchResult") return;

        var entry = inflight.get(msg.reqId);
        if (!entry) return;
        inflight.delete(msg.reqId);

        if (!state.enabled || entry.gen !== state.generation) {
            return;
        }

        var results = msg.texts;
        if (!Array.isArray(results)) return;

        isApplying = true;
        try {
            var count = Math.min(entry.targets.length, results.length);
            for (var i = 0; i < count; i++) {
                var t = entry.targets[i];
                var out = results[i];
                if (typeof out !== "string") continue;
                if (t.kind === "text") {
                    var node = t.node;
                    if (node && node.isConnected && node.__vpOrig === t.orig) {
                        snapshotBlockOrig(node);
                        var padded = padInlineBoundaries(node, out);
                        node.__vpOut = padded;
                        if (node.nodeValue !== padded) {
                            node.nodeValue = padded;
                        }
                    }
                } else if (t.kind === "title") {
                    if (origTitle === t.orig) {
                        lastOutTitle = out;
                        document.title = out;
                    }
                } else if (t.kind === "attr") {
                    var el = t.el;
                    if (el && el.isConnected && t.rec.orig === t.orig) {
                        t.rec.out = out;
                        el.setAttribute(t.attr, out);
                    }
                }
            }
        } finally {
            isApplying = false;
        }
    }

    function trackAttr(el, attr) {
        if (!el || !el.getAttribute) return;
        var val = el.getAttribute(attr);
        if (!val || !hasCjk(val)) return;

        var existing = null;
        trackedAttrs.forEach(function (rec) {
            if (rec.el === el && rec.attr === attr) existing = rec;
        });
        if (existing) {
            if (val === existing.out) return;
            existing.orig = val;
            existing.out = null;
        } else {
            existing = { el: el, attr: attr, orig: val, out: null };
            trackedAttrs.add(existing);
        }
        pendingMeta = true;
    }

    function queueTextNode(node) {
        if (!node || node.nodeType !== 3) return;
        var parent = node.parentNode;
        if (!parent || shouldSkipElement(parent)) return;
        var val = node.nodeValue;
        if (!val || !val.trim()) return;

        if (node.__vpOut !== undefined && val === node.__vpOut) {
            return;
        }
        if (hasConvertible(val)) {
            node.__vpOrig = val;
            node.__vpOut = undefined;
            if (hasCjk(val)) {
                snapshotBlockOrig(node);
            }
            trackedNodes.add(node);
            if (state.enabled) {
                pendingNodes.add(node);
            }
        }
    }

    function scanSubtree(root) {
        if (!root) return;
        if (root.nodeType === 3) {
            queueTextNode(root);
            return;
        }
        if (root.nodeType !== 1 && root.nodeType !== 9) return;
        if (root.nodeType === 1 && shouldSkipElement(root)) return;

        var walker = document.createTreeWalker(
            root,
            NodeFilter.SHOW_TEXT,
            {
                acceptNode: function (node) {
                    var p = node.parentNode;
                    if (!p || p.nodeType !== 1) return NodeFilter.FILTER_REJECT;
                    if (shouldSkipElement(p)) return NodeFilter.FILTER_REJECT;
                    var v = node.nodeValue;
                    if (!v || !hasConvertible(v)) return NodeFilter.FILTER_SKIP;
                    return NodeFilter.FILTER_ACCEPT;
                }
            },
            false
        );

        var current;
        while ((current = walker.nextNode())) {
            queueTextNode(current);
        }

        if (root.querySelectorAll) {
            var inputs = root.querySelectorAll("input[placeholder], textarea[placeholder], input[type='button'][value], input[type='submit'][value]");
            for (var i = 0; i < inputs.length; i++) {
                var el = inputs[i];
                if (el.hasAttribute("placeholder")) trackAttr(el, "placeholder");
                var type = (el.getAttribute("type") || "").toLowerCase();
                if ((type === "button" || type === "submit") && el.hasAttribute("value")) {
                    trackAttr(el, "value");
                }
            }
        }

        if (document.title && hasCjk(document.title) && document.title !== lastOutTitle) {
            origTitle = document.title;
            lastOutTitle = null;
            pendingMeta = true;
        }
    }

    function isNearViewport(node) {
        try {
            var el = node.parentElement;
            if (!el || !el.getBoundingClientRect) return false;
            var rect = el.getBoundingClientRect();
            var vh = window.innerHeight || 800;
            return rect.bottom >= -200 && rect.top <= vh + 600;
        } catch (_) {
            return false;
        }
    }

    function pruneDisconnected() {
        trackedNodes.forEach(function (n) {
            if (!n.isConnected) trackedNodes.delete(n);
        });
        trackedAttrs.forEach(function (rec) {
            if (!rec.el || !rec.el.isConnected) trackedAttrs.delete(rec);
        });
    }

    function scheduleFlush() {
        if (!state.enabled) return;
        if (pendingTimer !== null) return;
        pendingTimer = setTimeout(function () {
            pendingTimer = null;
            flushQueue();
        }, DEBOUNCE_MS);
    }

    function sendChunk(targets) {
        if (!targets.length) return;
        if (!bindNativeListener()) {
            setTimeout(function () {
                if (state.enabled && bindNativeListener()) sendChunk(targets);
            }, 60);
            return;
        }

        var texts = new Array(targets.length);
        var caps = new Array(targets.length);
        for (var i = 0; i < targets.length; i++) {
            texts[i] = targets[i].orig;
            caps[i] = targets[i].kind === "text" ? isSentenceStartNode(targets[i].node) : true;
        }
        var reqId = nextReqId++;
        inflight.set(reqId, { gen: state.generation, targets: targets });

        try {
            window.vpNative.postMessage(JSON.stringify({
                type: "batch",
                reqId: reqId,
                mode: state.mode,
                texts: texts,
                caps: caps
            }));
        } catch (_) {
            inflight.delete(reqId);
        }
    }

    function flushQueue() {
        if (!state.enabled) {
            pendingNodes.clear();
            pendingMeta = false;
            return;
        }
        if (isBotCheckPage()) {
            pendingNodes.clear();
            pendingMeta = false;
            if (trackedNodes.size) restoreOriginal();
            return;
        }

        pruneDisconnected();

        var near = [];
        var far = [];

        pendingNodes.forEach(function (node) {
            if (!node.isConnected || !node.__vpOrig) return;
            var item = { kind: "text", node: node, orig: node.__vpOrig };
            if (isNearViewport(node)) {
                near.push(item);
            } else {
                far.push(item);
            }
        });
        pendingNodes.clear();

        var metaItems = [];
        if (pendingMeta) {
            pendingMeta = false;
            if (origTitle && hasCjk(origTitle)) {
                metaItems.push({ kind: "title", orig: origTitle });
            }
            trackedAttrs.forEach(function (rec) {
                if (rec.el && rec.el.isConnected && rec.orig && hasCjk(rec.orig)) {
                    metaItems.push({ kind: "attr", el: rec.el, attr: rec.attr, rec: rec, orig: rec.orig });
                }
            });
        }

        var ordered = metaItems.concat(near, far);
        for (var i = 0; i < ordered.length; i += BATCH_SIZE) {
            sendChunk(ordered.slice(i, i + BATCH_SIZE));
        }
    }

    function restoreOriginal() {
        state.generation++;
        inflight.clear();
        pendingNodes.clear();
        pendingMeta = false;
        if (pendingTimer !== null) {
            clearTimeout(pendingTimer);
            pendingTimer = null;
        }

        isApplying = true;
        try {
            trackedNodes.forEach(function (node) {
                if (node.isConnected && node.__vpOrig !== undefined) {
                    node.__vpOut = undefined;
                    if (node.nodeValue !== node.__vpOrig) {
                        node.nodeValue = node.__vpOrig;
                    }
                }
            });
            trackedAttrs.forEach(function (rec) {
                if (rec.el && rec.el.isConnected && rec.orig !== undefined) {
                    rec.out = null;
                    rec.el.setAttribute(rec.attr, rec.orig);
                }
            });
            if (origTitle !== null) {
                lastOutTitle = null;
                document.title = origTitle;
            }
        } finally {
            isApplying = false;
        }
    }

    function reconvertAll() {
        state.generation++;
        inflight.clear();
        pendingNodes.clear();
        if (!state.enabled) return;
        if (isBotCheckPage()) return;

        pruneDisconnected();
        trackedNodes.forEach(function (node) {
            if (node.isConnected && node.__vpOrig && hasConvertible(node.__vpOrig)) {
                node.__vpOut = undefined;
                pendingNodes.add(node);
            }
        });
        if (origTitle && hasCjk(origTitle)) {
            lastOutTitle = null;
            pendingMeta = true;
        }
        trackedAttrs.forEach(function (rec) {
            if (rec.el && rec.el.isConnected && rec.orig && hasCjk(rec.orig)) {
                rec.out = null;
                pendingMeta = true;
            }
        });
        if (document.body) {
            scanSubtree(document.body);
        }
        flushQueue();
    }

    function startObserver() {
        if (observer || !document.documentElement) return;
        observer = new MutationObserver(function (mutations) {
            if (isApplying) return;
            if (isBotCheckPage()) {
                try { observer.disconnect(); } catch (_) {}
                pendingNodes.clear();
                pendingMeta = false;
                if (trackedNodes.size) restoreOriginal();
                return;
            }
            var foundNew = false;
            for (var i = 0; i < mutations.length; i++) {
                var m = mutations[i];
                if (m.type === "characterData") {
                    var t = m.target;
                    if (t && t.nodeType === 3) {
                        if (t.__vpOut !== undefined && t.nodeValue === t.__vpOut) continue;
                        if (hasConvertible(t.nodeValue)) {
                            t.__vpOrig = t.nodeValue;
                            t.__vpOut = undefined;
                            trackedNodes.add(t);
                            if (state.enabled) {
                                pendingNodes.add(t);
                                foundNew = true;
                            }
                        }
                    }
                } else if (m.type === "childList" && m.addedNodes && m.addedNodes.length) {
                    for (var j = 0; j < m.addedNodes.length; j++) {
                        var added = m.addedNodes[j];
                        if (added.nodeType === 1 && (added.id === THEME_STYLE_ID || added.id === ADBLOCK_STYLE_ID || added.id === UNLOCK_SELECT_STYLE_ID)) {
                            continue;
                        }
                        scanSubtree(added);
                        foundNew = true;
                    }
                }
            }
            if (foundNew && state.enabled) {
                scheduleFlush();
            }
        });
        observer.observe(document.documentElement, {
            childList: true,
            subtree: true,
            characterData: true
        });
    }

    function getSelectionContext() {
        var sel = window.getSelection ? window.getSelection() : null;
        if (!sel || sel.rangeCount === 0) {
            return { selectedText: "", origParagraph: "", viParagraph: "", viStart: 0, viEnd: 0, isConverted: false };
        }
        var selectedText = sel.toString().trim();
        if (!selectedText) {
            return { selectedText: "", origParagraph: "", viParagraph: "", viStart: 0, viEnd: 0, isConverted: false };
        }

        var range = sel.getRangeAt(0);
        var anchor = range.startContainer;
        var block = getEnclosingBlock(anchor);

        // Prefer the exact text node if selection stays inside one converted node (most accurate alignment!)
        if (anchor && anchor.nodeType === 3 && range.endContainer === anchor && anchor.__vpOrig) {
            var fullVi = anchor.nodeValue || "";
            var s = Math.min(range.startOffset, range.endOffset);
            var e = Math.max(range.startOffset, range.endOffset);
            return {
                selectedText: selectedText,
                origParagraph: anchor.__vpOrig,
                viParagraph: fullVi,
                viStart: s,
                viEnd: e,
                isConverted: true
            };
        }

        // Otherwise reconstruct block-level origParagraph and viParagraph
        var origParts = [];
        var viParts = [];
        var viStart = -1;
        var viEnd = -1;
        var viCursor = 0;
        var anyConverted = false;

        if (block) {
            var walker = document.createTreeWalker(
                block,
                NodeFilter.SHOW_TEXT,
                {
                    acceptNode: function (n) {
                        var p = n.parentNode;
                        if (!p || shouldSkipElement(p)) return NodeFilter.FILTER_REJECT;
                        return NodeFilter.FILTER_ACCEPT;
                    }
                },
                false
            );
            var n;
            while ((n = walker.nextNode())) {
                var curVi = n.nodeValue || "";
                var curOrig = n.__vpOrig || curVi;
                if (n.__vpOrig) anyConverted = true;

                if (n === range.startContainer) {
                    viStart = viCursor + range.startOffset;
                }
                if (n === range.endContainer) {
                    viEnd = viCursor + range.endOffset;
                }
                origParts.push(curOrig);
                viParts.push(curVi);
                viCursor += curVi.length;
            }
        }

        var viPara = viParts.join("");
        var origPara = origParts.join("");
        if (viStart < 0 || viEnd < 0) {
            var idx = viPara.indexOf(selectedText);
            if (idx >= 0) {
                viStart = idx;
                viEnd = idx + selectedText.length;
            } else {
                viStart = 0;
                viEnd = viPara.length;
            }
        }
        return {
            selectedText: selectedText,
            origParagraph: origPara,
            viParagraph: viPara,
            viStart: Math.min(viStart, viEnd),
            viEnd: Math.max(viStart, viEnd),
            isConverted: anyConverted && state.enabled
        };
    }

    function resolveHref(rawHref, baseUrl) {
        if (!rawHref || rawHref.indexOf("javascript:") === 0) return "";
        try {
            return baseUrl ? new URL(rawHref, baseUrl).href : rawHref;
        } catch (_) {
            return rawHref;
        }
    }

    function extractArticleFromDoc(doc, pageUrl) {
        var rule = (doc === document && window.__VP_SITE_RULE__) ? window.__VP_SITE_RULE__ : null;
        var titleEl = (rule && rule.titleSelector) ? doc.querySelector(rule.titleSelector) : null;
        if (!titleEl) titleEl = doc.querySelector("h1");
        var titleOrig = "";
        if (titleEl) {
            var tw = doc.createTreeWalker(titleEl, NodeFilter.SHOW_TEXT, null, false);
            var tn;
            while ((tn = tw.nextNode())) {
                titleOrig += (tn.__vpOrig || tn.nodeValue || "");
            }
            titleOrig = titleOrig.replace(/\s+/g, " ").trim();
            if (!hasCjk(titleOrig) && titleEl.__vpOrigBlock && hasCjk(titleEl.__vpOrigBlock)) {
                titleOrig = titleEl.__vpOrigBlock;
            }
        }
        var isLive = (doc === document);
        if (!hasCjk(titleOrig) && isLive && origTitle && hasCjk(origTitle)) {
            titleOrig = origTitle.trim();
        }
        titleOrig = (titleOrig || (isLive ? origTitle : "") || doc.title || "").trim();
        var titleVi = (titleEl ? titleEl.textContent : doc.title || "").trim();

        // Find primary content container (dynamic Site Rule first, then generic heuristics)
        var container = (rule && rule.contentSelector) ? doc.querySelector(rule.contentSelector) : null;
        if (!container) {
            container = doc.querySelector("#chaptercontent, #content, .read-content, .content-body, .chapter-content, article, main");
        }
        if (!container) {
            var bestScore = 0;
            var candidates = doc.querySelectorAll("div, section");
            for (var c = 0; c < candidates.length; c++) {
                var el = candidates[c];
                if (shouldSkipElement(el)) continue;
                var ps = el.querySelectorAll("p");
                if (ps.length === 0) continue;
                var score = 0;
                for (var k = 0; k < ps.length; k++) {
                    score += (ps[k].textContent || "").length;
                }
                if (score > bestScore) {
                    bestScore = score;
                    container = el;
                }
            }
        }
        if (!container) container = doc.body;

        var skipSelectors = (rule && Array.isArray(rule.removeSelectors) && rule.removeSelectors.length > 0)
            ? rule.removeSelectors.join(", ")
            : "";

        var origParagraphs = [];
        function collectOrigText(node) {
            var out = "";
            var walker = doc.createTreeWalker(
                node,
                NodeFilter.SHOW_TEXT,
                {
                    acceptNode: function (n) {
                        var p = n.parentNode;
                        if (!p || shouldSkipElement(p)) return NodeFilter.FILTER_REJECT;
                        if (skipSelectors && p.closest && p.closest(skipSelectors)) return NodeFilter.FILTER_REJECT;
                        var tag = p.tagName ? p.tagName.toUpperCase() : "";
                        if (tag === "BUTTON" || tag === "INPUT" || tag === "SELECT") return NodeFilter.FILTER_REJECT;
                        return NodeFilter.FILTER_ACCEPT;
                    }
                },
                false
            );
            var cur;
            while ((cur = walker.nextNode())) {
                out += (cur.__vpOrig || cur.nodeValue || "");
            }
            out = out.replace(/\s+/g, " ").trim();
            if (!hasCjk(out) && node && node.__vpOrigBlock && hasCjk(node.__vpOrigBlock)) {
                return node.__vpOrigBlock;
            }
            return out;
        }

        if (container) {
            var blocks = container.querySelectorAll("p, h2, h3, li, .chapter-divider");
            if (blocks.length >= 2) {
                for (var i = 0; i < blocks.length; i++) {
                    var b = blocks[i];
                    if (shouldSkipElement(b)) continue;
                    if (skipSelectors && b.closest && b.closest(skipSelectors)) continue;
                    var t = collectOrigText(b);
                    if (t.length > 0) origParagraphs.push(t);
                }
            } else {
                var raw = collectOrigText(container);
                if (raw.length > 0) {
                    var split = raw.split(/\n+/);
                    for (var j = 0; j < split.length; j++) {
                        var s = split[j].trim();
                        if (s.length > 0) origParagraphs.push(s);
                    }
                }
            }
        }

        var prevUrl = "";
        var nextUrl = "";
        if (rule && rule.prevSelector) {
            var prevEl = doc.querySelector(rule.prevSelector);
            if (prevEl) prevUrl = resolveHref(prevEl.getAttribute("href") || prevEl.href || "", pageUrl);
        }
        if (rule && rule.nextSelector) {
            var nextEl = doc.querySelector(rule.nextSelector);
            if (nextEl) nextUrl = resolveHref(nextEl.getAttribute("href") || nextEl.href || "", pageUrl);
        }
        if (!prevUrl) {
            var linkPrev = doc.querySelector("head link[rel='prev'][href], link[rel='prev'][href]");
            if (linkPrev) prevUrl = resolveHref(linkPrev.getAttribute("href") || "", pageUrl);
        }
        if (!nextUrl) {
            var linkNext = doc.querySelector("head link[rel='next'][href], link[rel='next'][href]");
            if (linkNext) nextUrl = resolveHref(linkNext.getAttribute("href") || "", pageUrl);
        }
        var links = doc.querySelectorAll("a[href]");
        for (var l = 0; l < links.length; l++) {
            var a = links[l];
            var txt = (a.textContent || "").trim().toLowerCase();
            var rawHref = a.getAttribute("href") || a.href || "";
            var href = resolveHref(rawHref, pageUrl);
            if (!href) continue;
            if (!prevUrl && (txt.indexOf("上一章") >= 0 || txt.indexOf("上一页") >= 0 || txt.indexOf("前章") >= 0 || txt.indexOf("上一节") >= 0 || txt.indexOf("上一回") >= 0 || txt.indexOf("chương trước") >= 0 || txt === "prev")) {
                prevUrl = href;
            }
            if (!nextUrl && (txt.indexOf("下一章") >= 0 || txt.indexOf("下一页") >= 0 || txt.indexOf("下章") >= 0 || txt.indexOf("下一节") >= 0 || txt.indexOf("下一回") >= 0 || txt.indexOf("chương sau") >= 0 || txt === "next")) {
                nextUrl = href;
            }
        }

        // Numeric-neighbor fallback (e.g. 69shuba.tw /read/{book}/{chapterId}):
        // nav anchors may be icon-only or use www/.html variants; match by path + numeric id.
        if ((!prevUrl || !nextUrl) && pageUrl) {
            var pagePath = pageUrl;
            try { pagePath = new URL(pageUrl).pathname; } catch (_) {}
            var numMatch = pagePath.match(/^(.*?)(\d+)\/?(?:\.html?)?$/);
            if (numMatch) {
                var pathPrefix = numMatch[1];
                var curId = parseInt(numMatch[2], 10);
                if (!isNaN(curId) && curId > 0) {
                    for (var n = 0; n < links.length; n++) {
                        var nh = resolveHref(links[n].getAttribute("href") || links[n].href || "", pageUrl);
                        if (!nh) continue;
                        var nhPath = nh;
                        try { nhPath = new URL(nh).pathname; } catch (_) { nhPath = nh.split(/[?#]/)[0]; }
                        var nm = nhPath.match(/^(.*?)(\d+)\/?(?:\.html?)?$/);
                        if (!nm || nm[1] !== pathPrefix) continue;
                        var nid = parseInt(nm[2], 10);
                        if (!prevUrl && nid === curId - 1) prevUrl = nh;
                        if (!nextUrl && nid === curId + 1) nextUrl = nh;
                        if (prevUrl && nextUrl) break;
                    }
                    // Last resort for sequential /read/{book}/{chapterId} schemes whose nav
                    // anchors are icon/JS-driven: synthesize neighbor URLs on the same origin.
                    var readMatch = pagePath.match(/^\/read\/(\d+)\/(\d+)\/?(?:\.html?)?$/);
                    if (readMatch) {
                        var origin = "";
                        try { origin = new URL(pageUrl).origin; } catch (_) {}
                        if (origin) {
                            if (!prevUrl && curId > 1) prevUrl = origin + "/read/" + readMatch[1] + "/" + (curId - 1);
                            if (!nextUrl) nextUrl = origin + "/read/" + readMatch[1] + "/" + (curId + 1);
                        }
                    }
                }
            }
        }

        // Qidian mobile omits 上一章 from DOM; extract prev/next chapter IDs from SSR chapterInfo JSON
        if ((!prevUrl || !nextUrl) && pageUrl) {
            var qdMatch = pageUrl.match(/^(https?:\/\/[^\/]*qidian\.com)\/chapter\/(\d+)\/(\d+)/i);
            if (qdMatch) {
                var qdOrigin = qdMatch[1];
                var qdBookId = qdMatch[2];
                var qdPrevId = 0;
                var qdNextId = 0;
                try {
                    var ssrEl = doc.getElementById("vite-plugin-ssr_pageContext");
                    if (ssrEl && ssrEl.textContent) {
                        var ssrObj = JSON.parse(ssrEl.textContent);
                        var chInfo = ssrObj && ssrObj.pageContext && ssrObj.pageContext.pageProps &&
                            ssrObj.pageContext.pageProps.pageData && ssrObj.pageContext.pageProps.pageData.chapterInfo;
                        if (chInfo) {
                            qdPrevId = Number(chInfo.prev) || 0;
                            qdNextId = Number(chInfo.next) || 0;
                        }
                    }
                } catch (_) {}
                if (qdPrevId <= 0 || qdNextId <= 0) {
                    var htmlSrc = "";
                    try {
                        var ssrEl2 = doc.getElementById("vite-plugin-ssr_pageContext");
                        htmlSrc = (ssrEl2 && ssrEl2.textContent) ? ssrEl2.textContent : (doc.documentElement ? doc.documentElement.innerHTML : "");
                    } catch (_) {}
                    var infoMatch = htmlSrc ? htmlSrc.match(/"chapterInfo"\s*:\s*\{[\s\S]{0,1200}/) : null;
                    var searchBlob = infoMatch ? infoMatch[0] : htmlSrc;
                    if (qdPrevId <= 0 && searchBlob) {
                        var pm = searchBlob.match(/"prev"\s*:\s*(\d+)/);
                        if (pm) qdPrevId = Number(pm[1]) || 0;
                    }
                    if (qdNextId <= 0 && searchBlob) {
                        var nm = searchBlob.match(/"next"\s*:\s*(\d+)/);
                        if (nm) qdNextId = Number(nm[1]) || 0;
                    }
                }
                if (!prevUrl && qdPrevId > 0) {
                    prevUrl = qdOrigin + "/chapter/" + qdBookId + "/" + qdPrevId + "/";
                }
                if (!nextUrl && qdNextId > 0) {
                    nextUrl = qdOrigin + "/chapter/" + qdBookId + "/" + qdNextId + "/";
                }
            }
        }

        // Qidian SSR fallback: recover original Chinese title/paragraphs if Vue hydration recreated DOM text nodes
        var ssrChapterInfo = null;
        try {
            var ssrNode = doc.getElementById("vite-plugin-ssr_pageContext");
            if (ssrNode && ssrNode.textContent) {
                var parsedSsr = JSON.parse(ssrNode.textContent);
                ssrChapterInfo = parsedSsr && parsedSsr.pageContext && parsedSsr.pageContext.pageProps &&
                    parsedSsr.pageContext.pageProps.pageData && parsedSsr.pageContext.pageProps.pageData.chapterInfo;
            }
        } catch (_) {}
        if (ssrChapterInfo) {
            if (!hasCjk(titleOrig) && typeof ssrChapterInfo.chapterName === "string" && hasCjk(ssrChapterInfo.chapterName)) {
                titleOrig = ssrChapterInfo.chapterName.replace(/\s+/g, " ").trim();
            }
            var hasAnyCjkPara = false;
            for (var pIdx = 0; pIdx < origParagraphs.length; pIdx++) {
                if (hasCjk(origParagraphs[pIdx])) {
                    hasAnyCjkPara = true;
                    break;
                }
            }
            if (!hasAnyCjkPara && typeof ssrChapterInfo.content === "string" && hasCjk(ssrChapterInfo.content)) {
                var ssrParts = ssrChapterInfo.content.split(/<\/?p[^>]*>|<br\s*\/?>/i);
                var recovered = [];
                for (var sp = 0; sp < ssrParts.length; sp++) {
                    var cleanPart = ssrParts[sp].replace(/<[^>]+>/g, "").replace(/[\u3000\u00A0\s]+/g, " ").trim();
                    if (cleanPart.length > 0) recovered.push(cleanPart);
                }
                if (recovered.length > 0) {
                    origParagraphs = recovered;
                }
            }
        }

        return {
            titleOrig: titleOrig,
            titleVi: titleVi,
            origParagraphs: origParagraphs,
            prevUrl: prevUrl,
            nextUrl: nextUrl,
            pageUrl: pageUrl || ""
        };
    }

    function extractArticle() {
        return extractArticleFromDoc(document, window.location.href || "");
    }

    function extractFromHtml(htmlString, url) {
        if (!htmlString || typeof DOMParser === "undefined") return null;
        try {
            var parser = new DOMParser();
            var doc = parser.parseFromString(htmlString, "text/html");
            return extractArticleFromDoc(doc, url || "");
        } catch (_) {
            return null;
        }
    }

    function boot() {
        if (isBotCheckPage()) {
            try { if (observer) observer.disconnect(); } catch (_) {}
            return;
        }
        bindNativeListener();
        applyUnlockSelection();
        applyAdblockCss(state.adblock);
        applyThemeCss(state.theme);
        if (document.documentElement) {
            startObserver();
        }
        if (document.body) {
            scanSubtree(document.body);
            if (state.enabled) scheduleFlush();
        }
    }

    window.__vpControl = {
        setConfig: function (cfg) {
            if (!cfg) return;
            if (isBotCheckPage()) {
                if (typeof cfg.enabled === "boolean") state.enabled = cfg.enabled;
                if (typeof cfg.mode === "string") state.mode = cfg.mode;
                if (typeof cfg.theme === "string") state.theme = cfg.theme;
                if (typeof cfg.adblock === "boolean") state.adblock = cfg.adblock;
                return;
            }
            var prevEnabled = state.enabled;
            var prevMode = state.mode;
            if (typeof cfg.enabled === "boolean") state.enabled = cfg.enabled;
            if (typeof cfg.mode === "string") state.mode = cfg.mode;
            if (typeof cfg.theme === "string") applyThemeCss(cfg.theme);
            if (typeof cfg.adblock === "boolean") applyAdblockCss(cfg.adblock);

            if (!state.enabled && prevEnabled) {
                restoreOriginal();
            } else if (state.enabled && (!prevEnabled || prevMode !== state.mode)) {
                reconvertAll();
            }
        },
        reconvertAll: function () {
            if (isBotCheckPage()) return;
            reconvertAll();
        },
        applyCosmetic: function () {
            if (isBotCheckPage()) return;
            applyAdblockCss(state.adblock);
        },
        rescanNow: function () {
            if (isBotCheckPage()) return;
            applyUnlockSelection();
            if (document.body) scanSubtree(document.body);
            if (state.enabled) flushQueue();
        },
        getSelectionContext: function () {
            return getSelectionContext();
        },
        extractArticle: function () {
            return extractArticle();
        },
        getChapterNav: function () {
            var a = extractArticle();
            return { prevUrl: a.prevUrl || "", nextUrl: a.nextUrl || "" };
        },
        extractFromHtml: function (htmlString, url) {
            return extractFromHtml(htmlString, url);
        },
        getScrollY: function () {
            return Math.round(window.scrollY || window.pageYOffset || (document.documentElement ? document.documentElement.scrollTop : 0) || 0);
        },
        scrollToY: function (y) {
            var target = Math.max(0, Number(y) || 0);
            try {
                window.scrollTo(0, target);
            } catch (_) {}
            if (target > 0) {
                setTimeout(function () {
                    var cur = Math.round(window.scrollY || window.pageYOffset || 0);
                    if (Math.abs(cur - target) > 40) {
                        try { window.scrollTo(0, target); } catch (_) {}
                    }
                }, 150);
            }
        },
        getStats: function () {
            return {
                tracked: trackedNodes.size,
                enabled: state.enabled,
                mode: state.mode,
                theme: state.theme,
                adblock: state.adblock
            };
        }
    };

    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", boot, { once: true });
        if (document.documentElement) {
            startObserver();
        }
    } else {
        boot();
    }
})();
