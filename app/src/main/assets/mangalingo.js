/*
 * MangaLingo AI — script injetado no navegador integrado.
 * Responsável por: detectar texto HTML visível e imagens relevantes, pedir tradução/OCR ao
 * app via ponte JavaScript mínima (autenticada por token), substituir/restaurar texto e
 * desenhar a camada de tradução alinhada às imagens. Nunca altera a imagem original.
 */
(function () {
  'use strict';
  if (window.__mangalingo) { try { window.__mangalingo.wake(); } catch (e) {} return; }
  var TOKEN = '__TOKEN__';
  var B = window['__BRIDGE__'];
  if (!B || !document.documentElement) return;

  var cfg = {};
  function loadCfg() { try { cfg = JSON.parse(B.getConfig(TOKEN)) || {}; } catch (e) { cfg = {}; } }
  loadCfg();

  var S = { enabled: !!cfg.enabled, showOriginal: false, applying: 0, seq: 0, inflight: 0 };
  var textRecs = new Map();          // nó de texto -> {orig, tr}
  var doneNodes = new WeakSet();     // nós já processados (traduzidos ou ignorados)
  var pendingNodes = new WeakSet();
  var pendingReq = {};               // reqId -> [nós]
  var imgRecs = new Map();           // id -> registro
  var imgIds = new WeakMap();        // img -> id
  var imgSeq = 0;
  var LETTER = /[A-Za-zÀ-ɏͰ-ϿЀ-ӿ぀-ヿ㐀-鿿가-힯ᄀ-ᇿ]/;
  var SKIP_SEL = 'script,style,noscript,textarea,input,select,option,code,pre,kbd,samp,svg,math,canvas,iframe,' +
    'nav,[role="navigation"],[role="menu"],[role="menubar"],[contenteditable=""],[contenteditable="true"],' +
    '[translate="no"],.notranslate,.__ml-ov,.__ml-ui';

  // ---------- Estilos da camada ----------
  var style = document.createElement('style');
  style.className = '__ml-ui';
  style.textContent =
    '.__ml-ov{position:absolute;pointer-events:none;z-index:2147483000;margin:0;padding:0;border:0;overflow:visible;contain:layout style}' +
    '.__ml-hide .__ml-ov{display:none!important}' +
    '.__ml-b{position:absolute;box-sizing:border-box;display:flex;align-items:center;justify-content:center;pointer-events:auto;' +
    'overflow:hidden;text-align:center;line-height:1.13;-webkit-tap-highlight-color:transparent;cursor:pointer;' +
    'background-repeat:no-repeat;background-size:100% 100%;padding:2%}' +
    '.__ml-b span{display:block;width:100%;overflow-wrap:normal;word-break:normal;hyphens:auto;font-weight:700;letter-spacing:-0.01em}' +
    '.__ml-card{border-radius:14px;box-shadow:0 0 0 1px rgba(0,0,0,.08)}' +
    '.__ml-low{border:2px dashed rgba(255,92,122,.85);border-radius:8px;background:rgba(255,92,122,.07)}' +
    '.__ml-busy{position:absolute;width:26px;height:26px;border-radius:13px;background:rgba(16,16,20,.78);' +
    'display:flex;align-items:center;justify-content:center;pointer-events:none}' +
    '.__ml-busy:after{content:"";width:12px;height:12px;border:2px solid #ff5c7a;border-top-color:transparent;border-radius:50%;animation:__mlspin .8s linear infinite}' +
    '.__ml-err{position:absolute;font:600 11px sans-serif;color:#fff;background:rgba(180,40,60,.85);border-radius:8px;padding:3px 7px;pointer-events:none}' +
    '@keyframes __mlspin{to{transform:rotate(360deg)}}';
  (document.head || document.documentElement).appendChild(style);

  function pageLang() {
    var l = (document.documentElement.getAttribute('lang') || '').trim();
    return l ? l.toLowerCase() : '';
  }

  function withApplying(fn) { S.applying++; try { fn(); } finally { setTimeout(function () { S.applying--; }, 0); } }

  // ---------- Texto HTML ----------
  function inView(el, margin) {
    var r = el.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) return false;
    var vh = window.innerHeight || document.documentElement.clientHeight;
    return r.bottom >= -margin * vh && r.top <= vh * (1 + margin);
  }

  function collectTextNodes(limitChars) {
    var out = [], chars = 0, visCache = new Map();
    if (!document.body) return out;
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
    var n;
    while ((n = walker.nextNode())) {
      if (doneNodes.has(n) || pendingNodes.has(n)) continue;
      var v = n.nodeValue;
      if (!v || v.length < 2 || !LETTER.test(v)) continue;
      var el = n.parentElement;
      if (!el || el.closest(SKIP_SEL)) continue;
      var vis = visCache.get(el);
      if (vis === undefined) { vis = inView(el, 1.0); visCache.set(el, vis); }
      if (!vis) continue;
      var t = v.trim();
      if (t.length > 4000) { doneNodes.add(n); continue; }
      out.push(n); chars += t.length;
      if (out.length >= 60 || chars >= limitChars) break;
    }
    return out;
  }

  function scanTexts() {
    if (!S.enabled || S.showOriginal || !cfg.translateHtml) return;
    var rounds = 0;
    while (S.inflight < 3 && rounds++ < 3) {
      var nodes = collectTextNodes(4500);
      if (!nodes.length) return;
      var id = 't' + (++S.seq);
      pendingReq[id] = nodes;
      nodes.forEach(function (x) { pendingNodes.add(x); });
      S.inflight++;
      var texts = nodes.map(function (x) { return x.nodeValue.trim(); });
      try { B.translateTexts(TOKEN, id, JSON.stringify(texts), pageLang(), document.title || ''); }
      catch (e) { S.inflight--; delete pendingReq[id]; return; }
    }
  }

  function onTexts(id, results, err) {
    var nodes = pendingReq[id];
    delete pendingReq[id];
    S.inflight = Math.max(0, S.inflight - 1);
    if (!nodes) return;
    withApplying(function () {
      nodes.forEach(function (node, i) {
        pendingNodes.delete(node);
        if (err) return; // tentará de novo na próxima varredura
        doneNodes.add(node);
        var tr = results && results[i];
        if (typeof tr !== 'string' || !node.isConnected) return;
        var v = node.nodeValue;
        var lead = v.match(/^\s*/)[0], trail = v.match(/\s*$/)[0];
        var full = lead + tr + trail;
        textRecs.set(node, { orig: v, tr: full });
        if (!S.showOriginal) node.nodeValue = full;
      });
    });
    if (!err) schedule(scanTexts, 120);
  }

  function applyTextMode() {
    withApplying(function () {
      textRecs.forEach(function (rec, node) {
        if (!node.isConnected) { textRecs.delete(node); return; }
        node.nodeValue = S.showOriginal ? rec.orig : rec.tr;
      });
    });
  }

  // ---------- Imagens ----------
  function isCandidate(img) {
    if (!img || img.closest('.__ml-ov,.__ml-ui')) return false;
    if (!img.complete || !img.naturalWidth) return false;
    var r = img.getBoundingClientRect();
    if (r.width < 120 || r.height < 90) return false;
    if (img.naturalWidth < 150 || img.naturalHeight < 120) return false;
    return true;
  }

  function sameOrigin(src) {
    try { return new URL(src, location.href).origin === location.origin; } catch (e) { return false; }
  }

  function canvasData(img) {
    try {
      var w = img.naturalWidth, h = img.naturalHeight;
      if (w * h > 40e6) return '';
      var c = document.createElement('canvas');
      c.width = w; c.height = h;
      c.getContext('2d').drawImage(img, 0, 0);
      return c.toDataURL('image/jpeg', 0.93);
    } catch (e) { return ''; }
  }

  function recFor(img) {
    var id = imgIds.get(img);
    if (id && imgRecs.has(id)) return imgRecs.get(id);
    id = 'i' + (++imgSeq);
    imgIds.set(img, id);
    var rec = { id: id, img: img, src: '', status: 'new', data: null, ov: null, cap: false };
    imgRecs.set(id, rec);
    if (window.ResizeObserver) { try { ro.observe(img); } catch (e) {} }
    return rec;
  }

  function requestImage(img) {
    if (!S.enabled || S.showOriginal || !cfg.translateImages) return;
    if (!isCandidate(img)) return;
    var rec = recFor(img);
    var src = img.currentSrc || img.src || '';
    if (rec.src && rec.src !== src) resetRec(rec);
    if (rec.status !== 'new') return;
    rec.src = src;
    rec.status = 'busy';
    showBusy(rec);
    var data = '';
    if (src.indexOf('data:') === 0) data = src;
    else if (src.indexOf('blob:') === 0 || sameOrigin(src)) data = canvasData(img);
    try { B.processImage(TOKEN, rec.id, src, data, pageLang(), document.title || ''); }
    catch (e) { rec.status = 'new'; hideBusy(rec); }
  }

  // Fallback: captura da área visível da imagem (sites que bloqueiam o download direto).
  function requestCapture(rec) {
    var r = rec.img.getBoundingClientRect();
    var vh = window.innerHeight, vw = window.innerWidth;
    var top = Math.max(0, r.top), bottom = Math.min(vh, r.bottom);
    var left = Math.max(0, r.left), right = Math.min(vw, r.right);
    if (bottom - top < 60 || right - left < 60) { rec.status = 'needcap'; return; }
    rec.status = 'busy';
    rec.capRange = { y0: (top - r.top) / r.height, y1: (bottom - r.top) / r.height, x0: (left - r.left) / r.width, x1: (right - r.left) / r.width };
    hideAllOverlays(true);
    try { B.captureRegion(TOKEN, rec.id, left, top, right - left, bottom - top, window.devicePixelRatio || 1, pageLang(), document.title || ''); }
    catch (e) { hideAllOverlays(false); rec.status = 'error'; }
  }

  function hideAllOverlays(h) { document.documentElement.classList.toggle('__ml-capturing', h); imgRecs.forEach(function (r) { if (r.ov) r.ov.style.visibility = h ? 'hidden' : ''; }); }

  function onImage(id, res, err, needCapture) {
    var rec = imgRecs.get(id);
    if (!rec) return;
    hideBusy(rec);
    if (rec.status === 'busy' && rec.capRange) hideAllOverlays(false);
    if (needCapture) {
      rec.cap = true;
      rec.capRange = null;
      requestCapture(rec);
      return;
    }
    if (err || !res) {
      rec.status = 'error';
      showError(rec, err || 'Falha');
      return;
    }
    if (rec.capRange) {
      // Converte coordenadas da região capturada para a imagem inteira.
      var cr = rec.capRange;
      res.blocks.forEach(function (b) {
        b.x = cr.x0 + b.x * (cr.x1 - cr.x0); b.w = b.w * (cr.x1 - cr.x0);
        b.y = cr.y0 + b.y * (cr.y1 - cr.y0); b.h = b.h * (cr.y1 - cr.y0);
      });
      rec.covered = (rec.covered || []).concat([[cr.y0, cr.y1]]);
      if (rec.data) res.blocks = rec.data.blocks.concat(res.blocks.map(function (b, k) { b.i = rec.data.blocks.length + k; return b; }));
      rec.capRange = null;
    }
    rec.data = res;
    rec.status = 'done';
    render(rec);
    if (res.error) showError(rec, res.error);
  }

  function resetRec(rec) {
    if (rec.ov && rec.ov.parentNode) rec.ov.parentNode.removeChild(rec.ov);
    rec.ov = null; rec.data = null; rec.status = 'new'; rec.covered = null; rec.capRange = null;
    hideBusy(rec);
  }

  function container() { return document.body || document.documentElement; }

  function origin() {
    var c = container();
    var cs = getComputedStyle(c);
    if (c === document.body && cs.position === 'static' && cs.transform === 'none') {
      return { x: -window.scrollX, y: -window.scrollY };
    }
    var cr = c.getBoundingClientRect();
    return { x: cr.left + c.clientLeft - c.scrollLeft, y: cr.top + c.clientTop - c.scrollTop };
  }

  function place(el, img, o) {
    var r = img.getBoundingClientRect();
    if (!img.isConnected || r.width === 0) { el.style.display = 'none'; return false; }
    el.style.display = '';
    el.style.left = (r.left - o.x) + 'px';
    el.style.top = (r.top - o.y) + 'px';
    el.style.width = r.width + 'px';
    el.style.height = r.height + 'px';
    return true;
  }

  function showBusy(rec) {
    if (rec.busy) return;
    var d = document.createElement('div');
    d.className = '__ml-ov __ml-ui';
    var s = document.createElement('div');
    s.className = '__ml-busy';
    s.style.right = '8px'; s.style.top = '8px';
    d.appendChild(s);
    container().appendChild(d);
    rec.busy = d;
    place(d, rec.img, origin());
  }
  function hideBusy(rec) { if (rec.busy && rec.busy.parentNode) rec.busy.parentNode.removeChild(rec.busy); rec.busy = null; }

  function showError(rec, msg) {
    var d = document.createElement('div');
    d.className = '__ml-ov __ml-ui';
    var s = document.createElement('div');
    s.className = '__ml-err';
    s.style.right = '6px'; s.style.top = '6px';
    s.textContent = 'MangaLingo: ' + String(msg).slice(0, 90);
    d.appendChild(s);
    container().appendChild(d);
    place(d, rec.img, origin());
    setTimeout(function () { if (d.parentNode) d.parentNode.removeChild(d); }, 6000);
  }

  function rgba(hex, a) {
    var m = /^#?([0-9a-f]{2})([0-9a-f]{2})([0-9a-f]{2})$/i.exec(hex || '');
    if (!m) return 'rgba(255,255,255,' + a + ')';
    return 'rgba(' + parseInt(m[1], 16) + ',' + parseInt(m[2], 16) + ',' + parseInt(m[3], 16) + ',' + a + ')';
  }

  function render(rec) {
    withApplying(function () {
      if (rec.ov && rec.ov.parentNode) rec.ov.parentNode.removeChild(rec.ov);
      var ov = document.createElement('div');
      ov.className = '__ml-ov';
      rec.ov = ov;
      var font = cfg.fontCss || 'sans-serif';
      (rec.data.blocks || []).forEach(function (b) {
        var el = document.createElement('div');
        el.className = '__ml-b';
        var x = b.x, y = b.y, w = b.w, h = b.h;
        if (b.v && b.mode !== 'low') { // balão vertical: alarga para caber texto horizontal
          var iw = (rec.data.w || 1), ih = (rec.data.h || 1);
          var nw = Math.min(1, Math.max(w * 1.9, (h * ih * 0.75) / iw)); x = Math.max(0, Math.min(1 - nw, x - (nw - w) / 2)); w = nw;
          var nh = h * 0.85; y = y + (h - nh) / 2; h = nh;
        }
        el.style.left = (x * 100) + '%'; el.style.top = (y * 100) + '%';
        el.style.width = (w * 100) + '%'; el.style.height = (h * 100) + '%';
        el.style.fontFamily = font;
        el.style.color = b.fg || '#111';
        if (b.mode === 'low' || !b.tr) {
          el.classList.add('__ml-low');
        } else if (b.mode === 'inpaint' && b.patch && !b.v) {
          el.style.backgroundImage = 'url("' + b.patch + '")';
        } else {
          el.classList.add('__ml-card');
          el.style.backgroundColor = rgba(b.bg, 1);
        }
        if (b.tr && b.mode !== 'low') {
          var span = document.createElement('span');
          span.textContent = b.tr;
          el.appendChild(span);
        }
        el.addEventListener('click', function (ev) {
          ev.preventDefault(); ev.stopPropagation();
          if (cfg.showOriginalOnTap) { try { B.onBlockTap(TOKEN, rec.id, b.i, b.src || '', b.tr || '', (rec.data && rec.data.lang) || ''); } catch (e) {} }
        }, true);
        b.el = el;
        ov.appendChild(el);
      });
      container().appendChild(ov);
      place(ov, rec.img, origin());
      fitAll(rec);
    });
  }

  function fitAll(rec) {
    if (!rec.data) return;
    rec.data.blocks.forEach(function (b) { if (b.el && b.tr && b.mode !== 'low') fit(b.el, b); });
  }

  function fit(el, b) {
    var span = el.firstChild;
    if (!span) return;
    var H = el.clientHeight, W = el.clientWidth;
    if (!H || !W) return;
    var scale = cfg.fontScale || 1;
    var lo = 6, hi = Math.max(8, Math.min(46, H * 0.8)) * scale, best = lo;
    for (var k = 0; k < 9; k++) {
      var mid = (lo + hi) / 2;
      span.style.fontSize = mid + 'px';
      if (span.scrollHeight <= H + 0.5 && span.scrollWidth <= W + 0.5) { best = mid; lo = mid; } else hi = mid;
    }
    span.style.fontSize = best + 'px';
    if (best <= 7 && b.grown) { span.style.overflowWrap = 'anywhere'; }
    if (best <= 7 && !b.grown) {
      // Não coube: cartão maior, centralizado na região original.
      b.grown = true;
      var t = parseFloat(el.style.top), hh = parseFloat(el.style.height);
      var nh = Math.min(hh * 1.7, 100); el.style.top = Math.max(0, t - (nh - hh) / 2) + '%'; el.style.height = nh + '%';
      el.style.backgroundImage = ''; el.classList.add('__ml-card'); el.style.backgroundColor = rgba(b.bg, 0.95);
      fit(el, b);
    }
  }

  function updateBlock(id, i, text) {
    var rec = imgRecs.get(id);
    if (!rec || !rec.data) return;
    rec.data.blocks.forEach(function (b) { if (b.i === i) { b.tr = text; if (b.mode === 'low') b.mode = 'card'; } });
    render(rec);
  }

  function repositionAll() {
    var o = origin();
    imgRecs.forEach(function (rec) {
      if (rec.ov) place(rec.ov, rec.img, o);
      if (rec.busy) place(rec.busy, rec.img, o);
    });
  }

  function scanImages() {
    if (!S.enabled || S.showOriginal || !cfg.translateImages) return;
    var imgs = document.images, vh = window.innerHeight;
    for (var k = 0; k < imgs.length; k++) {
      var img = imgs[k];
      var r = img.getBoundingClientRect();
      if (r.bottom < -0.5 * vh || r.top > 1.5 * vh) {
        // Saiu de perto da área visível: cancela trabalho pendente.
        var pid = imgIds.get(img), pr = pid && imgRecs.get(pid);
        if (pr && pr.status === 'busy' && !pr.capRange && (r.bottom < -3 * vh || r.top > 4 * vh)) {
          try { B.cancelImage(TOKEN, pr.id); } catch (e) {}
          pr.status = 'new'; hideBusy(pr);
        }
        continue;
      }
      var id = imgIds.get(img), rec = id && imgRecs.get(id);
      if (rec && rec.cap && (rec.status === 'done' || rec.status === 'needcap')) {
        // Captura parcial: verifica se a parte visível ainda não foi coberta.
        var y0 = Math.max(0, -r.top) / r.height, y1 = Math.min(vh - r.top, r.height) / r.height;
        var covered = (rec.covered || []).some(function (c) { return c[0] <= y0 + 0.05 && c[1] >= y1 - 0.05; });
        if (!covered) requestCapture(rec);
        continue;
      }
      requestImage(img);
    }
  }

  // ---------- Agendamento / observadores ----------
  var timers = {};
  function schedule(fn, ms) {
    var key = fn.name || 'f';
    clearTimeout(timers[key]);
    timers[key] = setTimeout(fn, ms);
  }

  function scanAll() { scanImages(); scanTexts(); }

  var ro = window.ResizeObserver ? new ResizeObserver(function (entries) {
    var o = origin();
    entries.forEach(function (e) {
      var id = imgIds.get(e.target), rec = id && imgRecs.get(id);
      if (rec && rec.ov) { place(rec.ov, rec.img, o); fitAll(rec); }
    });
  }) : null;

  var mo = new MutationObserver(function (muts) {
    if (S.applying) return;
    var relevant = false;
    for (var k = 0; k < muts.length; k++) {
      var m = muts[k];
      var t = m.target;
      if (t && t.nodeType === 1 && t.closest && t.closest('.__ml-ov,.__ml-ui')) continue;
      if (m.type === 'characterData') {
        var rec = textRecs.get(t);
        if (rec && t.nodeValue !== rec.tr && t.nodeValue !== rec.orig) { textRecs.delete(t); doneNodes.delete(t); }
        else if (rec) continue;
      }
      if (m.type === 'attributes' && t.tagName === 'IMG') {
        var id = imgIds.get(t), r = id && imgRecs.get(id);
        if (r && r.src && (t.currentSrc || t.src) !== r.src) resetRec(r);
      }
      relevant = true;
    }
    if (relevant) { schedule(scanAll, 450); schedule(repositionAll, 60); }
  });

  var rafPending = false;
  function onScroll() {
    if (!rafPending) { rafPending = true; requestAnimationFrame(function () { rafPending = false; repositionAll(); }); }
    schedule(scanAll, 300);
  }

  function start() {
    mo.observe(document.documentElement, { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ['src', 'srcset'] });
    window.addEventListener('scroll', onScroll, { passive: true, capture: true });
    window.addEventListener('resize', function () { repositionAll(); imgRecs.forEach(fitAll); schedule(scanAll, 300); }, { passive: true });
    document.addEventListener('load', function (e) { if (e.target && e.target.tagName === 'IMG') schedule(scanAll, 150); }, true);
    setInterval(function () { if (imgRecs.size) repositionAll(); }, 1200);
    setInterval(function () { if (S.enabled && !S.showOriginal) scanAll(); }, 2500);
    scanAll();
  }

  // ---------- API chamada pelo app ----------
  window.__mangalingo = {
    wake: function () { scanAll(); },
    onTexts: onTexts,
    onImage: onImage,
    updateBlock: updateBlock,
    setEnabled: function (on) { S.enabled = !!on; if (on) scanAll(); },
    setShowOriginal: function (on) {
      S.showOriginal = !!on;
      document.documentElement.classList.toggle('__ml-hide', S.showOriginal);
      applyTextMode();
      if (!on) scanAll();
    },
    reloadConfig: function () {
      loadCfg();
      S.enabled = !!cfg.enabled;
      imgRecs.forEach(function (r) { if (r.ov) { r.ov.querySelectorAll('.__ml-b').forEach(function (el) { el.style.fontFamily = cfg.fontCss; }); fitAll(r); } });
      scanAll();
    },
    reprocess: function () {
      imgRecs.forEach(resetRec);
      withApplying(function () { textRecs.forEach(function (rec, node) { if (node.isConnected) node.nodeValue = rec.orig; }); });
      textRecs.clear(); doneNodes = new WeakSet(); pendingNodes = new WeakSet(); pendingReq = {}; S.inflight = 0;
      scanAll();
    },
    stats: function () {
      var done = 0, busy = 0, err = 0, blocks = 0;
      imgRecs.forEach(function (r) { if (r.status === 'done') { done++; blocks += (r.data && r.data.blocks.length) || 0; } else if (r.status === 'busy') busy++; else if (r.status === 'error') err++; });
      return JSON.stringify({ images: done, busy: busy, errors: err, blocks: blocks, texts: textRecs.size, pendingTexts: S.inflight });
    }
  };

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
