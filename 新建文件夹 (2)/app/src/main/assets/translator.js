(function () {
    const SKIP_TAGS = new Set([
        'SCRIPT', 'STYLE', 'NOSCRIPT', 'CODE', 'PRE', 'TEXTAREA', 'INPUT',
        'SELECT', 'OPTION', 'SVG', 'MATH', 'CANVAS', 'IFRAME'
    ]);

    if (!window.__wptState) {
        window.__wptState = {
            translated: false,
            mode: 'bilingual', // 'bilingual' | 'replace'
            originalMap: new Map(),
            bilingualNodes: [],
            pendingCallbacks: new Map(),
            seq: 1
        };
    }

    const state = window.__wptState;

    function injectStyles() {
        if (document.getElementById('__wpt_style')) return;
        const style = document.createElement('style');
        style.id = '__wpt_style';
        style.textContent = `
            .wpt-trans {
                display: block;
                margin-top: 2px;
                color: #1d4ed8;
                font-size: 0.94em;
                line-height: 1.5;
                font-weight: 400;
                border-left: 2px solid #93c5fd;
                padding-left: 6px;
            }
            #__wpt_toast {
                position: fixed;
                left: 50%;
                bottom: 18px;
                transform: translateX(-50%);
                background: rgba(15, 23, 42, 0.88);
                color: #fff;
                padding: 8px 16px;
                border-radius: 20px;
                font-size: 13px;
                z-index: 2147483647;
                font-family: -apple-system, BlinkMacSystemFont, sans-serif;
                box-shadow: 0 4px 14px rgba(0, 0, 0, 0.2);
                transition: opacity 0.25s ease;
                pointer-events: none;
            }
        `;
        document.head.appendChild(style);
    }

    function showToast(msg, autoHideMs) {
        injectStyles();
        let el = document.getElementById('__wpt_toast');
        if (!el) {
            el = document.createElement('div');
            el.id = '__wpt_toast';
            document.body.appendChild(el);
        }
        el.textContent = msg;
        el.style.opacity = '1';
        if (window.__wptToastTimer) clearTimeout(window.__wptToastTimer);
        if (autoHideMs > 0) {
            window.__wptToastTimer = setTimeout(() => {
                if (el) el.style.opacity = '0';
            }, autoHideMs);
        }
    }

    function isVisible(el) {
        if (!el) return false;
        const style = window.getComputedStyle(el);
        if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') {
            return false;
        }
        return true;
    }

    function shouldSkipText(text) {
        const t = text.trim();
        if (t.length < 2) return true;
        // Skip pure numbers, punctuation, or URLs
        if (/^[\d\s.,:%$€£¥+\-/*=()[\]{}<>!?·—–'"|/\\]+$/.test(t)) return true;
        if (/^https?:\/\/\S+$/i.test(t)) return true;
        return false;
    }

    function collectTextNodes() {
        const nodes = [];
        const walker = document.createTreeWalker(
            document.body,
            NodeFilter.SHOW_TEXT,
            {
                acceptNode: function (node) {
                    const parent = node.parentElement;
                    if (!parent) return NodeFilter.FILTER_REJECT;
                    if (parent.classList && parent.classList.contains('wpt-trans')) {
                        return NodeFilter.FILTER_REJECT;
                    }
                    if (parent.isContentEditable) return NodeFilter.FILTER_REJECT;
                    let cur = parent;
                    while (cur && cur !== document.body) {
                        if (SKIP_TAGS.has(cur.tagName)) return NodeFilter.FILTER_REJECT;
                        cur = cur.parentElement;
                    }
                    if (!isVisible(parent)) return NodeFilter.FILTER_REJECT;
                    if (shouldSkipText(node.nodeValue || '')) return NodeFilter.FILTER_REJECT;
                    return NodeFilter.FILTER_ACCEPT;
                }
            }
        );

        let n;
        while ((n = walker.nextNode())) {
            nodes.push(n);
            if (nodes.length >= 250) break; // Cap per pass to keep page responsive
        }
        return nodes;
    }

    function restoreOriginal() {
        for (const el of state.bilingualNodes) {
            if (el && el.parentNode) el.parentNode.removeChild(el);
        }
        state.bilingualNodes = [];

        for (const [node, originalText] of state.originalMap.entries()) {
            if (node && node.parentNode) {
                node.nodeValue = originalText;
            }
        }
        state.originalMap.clear();
        state.translated = false;
        showToast('已恢复原文', 1800);
    }

    function applyBatch(nodes, translations, mode) {
        for (let i = 0; i < nodes.length; i++) {
            const node = nodes[i];
            const trans = (translations[i] || '').trim();
            if (!node || !node.parentNode || !trans) continue;

            const original = state.originalMap.has(node)
                ? state.originalMap.get(node)
                : node.nodeValue;

            if (!state.originalMap.has(node)) {
                state.originalMap.set(node, original);
            }

            if (trans.toLowerCase() === original.trim().toLowerCase()) continue;

            if (mode === 'replace') {
                node.nodeValue = trans;
            } else {
                const span = document.createElement('span');
                span.className = 'wpt-trans';
                span.textContent = trans;
                node.parentNode.insertBefore(span, node.nextSibling);
                state.bilingualNodes.push(span);
            }
        }
    }

    window.__wptReceiveTranslation = function (requestId, jsonResult) {
        const cb = state.pendingCallbacks.get(requestId);
        if (!cb) return;
        state.pendingCallbacks.delete(requestId);
        try {
            const data = JSON.parse(jsonResult);
            cb(data);
        } catch (e) {
            cb([]);
        }
    };

    window.__wptStartTranslate = function (targetLang, mode) {
        injectStyles();
        if (state.translated) {
            restoreOriginal();
        }
        state.mode = mode || 'bilingual';

        const nodes = collectTextNodes();
        if (nodes.length === 0) {
            showToast('未检测到可翻译的文本', 2000);
            return;
        }

        state.translated = true;
        const BATCH_SIZE = 15;
        let idx = 0;
        let doneCount = 0;

        function nextBatch() {
            if (!state.translated) return;
            if (idx >= nodes.length) {
                showToast(`翻译完成（${doneCount} 段）`, 2200);
                return;
            }

            const batchNodes = nodes.slice(idx, idx + BATCH_SIZE);
            const batchTexts = batchNodes.map(n => n.nodeValue.trim());
            idx += BATCH_SIZE;

            showToast(`正在翻译… ${Math.min(doneCount + batchNodes.length, nodes.length)}/${nodes.length}`, 0);

            const reqId = 'r_' + (state.seq++);
            state.pendingCallbacks.set(reqId, function (translations) {
                if (!state.translated) return;
                applyBatch(batchNodes, translations, state.mode);
                doneCount += batchNodes.length;
                nextBatch();
            });

            if (window.AndroidTranslator && window.AndroidTranslator.translateBatch) {
                window.AndroidTranslator.translateBatch(
                    reqId,
                    JSON.stringify(batchTexts),
                    targetLang || 'zh-CN'
                );
            } else {
                showToast('翻译桥接未就绪', 2000);
            }
        }

        nextBatch();
    };

    window.__wptRestore = function () {
        restoreOriginal();
    };
})();
