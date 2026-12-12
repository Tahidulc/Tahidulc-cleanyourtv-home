// The pop-up looks (looks.html): fifteen lower thirds for the match's moments, ported from the mock-ups. Thirteen share
// one layout (the tab, the bar of crest, name, score, name, crest, the scorer under it), each restyled by its block in
// looks.css; two (angled, glossy) are drawn part by part. Every look plays the same moments (Moments.KINDS): the kick-off
// (the teams), after a goal ('restart': it opens on the score before the goal and the scoring side's number ticks over
// with the look's own flash, then the scorer, the minute and any assist), the second half and full time.
// Given window.LOOK_CFG (looks-host.js) it sets window.LOOK = {draw(t), times {tick, out, end}, rect()} and calls
// onBroadcastReady() once its fonts and crests are in. draw(t) places everything for t seconds in, by transform and
// opacity only; nothing is made per frame. Lighter motion (cfg.light): the parts stand still and fade in and out, the
// tick and the scorer's line keep their short moves.
(function () {
  const C = window.LOOK_CFG || {};
  // the looks, in the menus' order (PopLooks.LOOKS)
  const LOOKS = ['angled', 'glossy', 'silver', 'blocks', 'clean', 'neon', 'minimal', 'chrome', 'panels', 'pills', 'gold', 'purple', 'stars', 'pattern', 'mint'];
  const look = LOOKS.indexOf(C.look) >= 0 ? C.look : 'silver';
  const KIND = ['kickoff', 'restart', 'second', 'full'].indexOf(C.kind) >= 0 ? C.kind : 'kickoff';
  const STATE = { kickoff: 'KICK-OFF', restart: 'GOAL', second: 'SECOND HALF', full: 'FULL TIME' };
  // each moment's times (s): the tick of a goal's score, its scorer's line, the close (or the hand-back) and the end
  const SHARED_T = {
    kickoff: { tick: -1, scorer: -1, out: 4.0, end: 5.0 },
    restart: { tick: 1.5, scorer: 2.3, out: 4.6, end: 5.6 },
    second: { tick: -1, scorer: -1, out: 3.6, end: 4.6 },
    full: { tick: -1, scorer: -1, out: 3.6, end: 4.6 },
  };
  const PARTS_T = {
    kickoff: { tick: -1, scorer: -1, out: 3.2, end: 4.0 },
    restart: { tick: 1.3, scorer: 2.0, out: 4.4, end: 5.3 },
    second: { tick: -1, scorer: -1, out: 3.2, end: 4.0 },
    full: { tick: -1, scorer: -1, out: 3.2, end: 4.0 },
  };
  // the shared looks' pace (1: the base; less is quicker)
  const SPEED = { silver: 1.0, blocks: 0.9, clean: 1.0, neon: 0.65, minimal: 1.1, chrome: 1.15, panels: 0.75, pills: 1.0, gold: 1.3, purple: 0.9, stars: 1.25, pattern: 0.9, mint: 0.7 };
  // how the shared looks' tab and scorer come: from the default (rising, dropping), as a whole, or wiped from the left
  const TABM = { blocks: 'tab-whole', clean: 'tab-whole', neon: 'tab-wipe', minimal: 'tab-whole', panels: 'tab-whole', gold: 'tab-wipe', purple: 'tab-wipe', stars: 'tab-whole', pattern: 'tab-whole', mint: 'tab-wipe' };
  const SUBM = { neon: 'sub-wipe', minimal: 'sub-whole', gold: 'sub-wipe', purple: 'sub-wipe', stars: 'sub-whole', mint: 'sub-wipe' };
  const PARTS = look === 'angled' || look === 'glossy';
  const T = (PARTS ? PARTS_T : SHARED_T)[KIND];
  const LIGHT = !!C.light;
  // lighter motion: the whole fades in and out in this long
  const FADE = 0.3;

  const cl = (x) => (x < 0 ? 0 : x > 1 ? 1 : x);
  const prog = (t, a, b) => cl((t - a) / (b - a));
  const eo = (x) => 1 - Math.pow(1 - cl(x), 3);
  const ei = (x) => Math.pow(cl(x), 3);
  const eob = (x) => { const s = 1.5; x = cl(x) - 1; return 1 + (s + 1) * x * x * x + s * x * x; };

  // ---- what it shows ----
  const pair = (v, d) => (Array.isArray(v) && v.length === 2 ? [+v[0] || 0, +v[1] || 0] : d);
  const SCORE = pair(C.score, [0, 0]);
  const GOAL = KIND === 'restart';
  const SIDE = GOAL && (C.side === 1 || C.side === 2) ? C.side : 0;
  const PREV = SIDE ? pair(C.prev, SCORE) : SCORE;
  const TICK = SIDE && (PREV[0] !== SCORE[0] || PREV[1] !== SCORE[1]) ? T.tick : -1;
  const SCORER = GOAL && C.scorer ? String(C.scorer) : '';
  const team = (s) => ({ name: String((s && s.name) || ''), short: String((s && (s.short || s.name)) || '').slice(0, 3),
    crest: (s && s.crest) || '', color: hex(s && s.color, '#1b3f8f'), color2: hex(s && s.color2, '#ffffff') });
  const HOME = team(C.home), AWAY = team(C.away);
  const COMP = String(C.compName || '').toUpperCase();

  function hex(v, d) {
    const s = String(v || '').trim();
    return /^#?[0-9a-fA-F]{6}$/.test(s) ? (s[0] === '#' ? s : '#' + s) : d;
  }
  function rgb(h) { const n = parseInt(h.slice(1), 16); return [(n >> 16) & 255, (n >> 8) & 255, n & 255]; }
  function lum(h) {
    const c = rgb(h).map((v) => { v /= 255; return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); });
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
  }
  // white or near-black words on a colour, whichever reads better
  const ink = (h) => (1.05 / (lum(h) + 0.05) >= (lum(h) + 0.05) / 0.056 ? '#ffffff' : '#111111');
  function lighter(h, k) { const c = rgb(h).map((v) => Math.round(v + (255 - v) * k)); return 'rgb(' + c.join(',') + ')'; }

  const root = document.createElement('div');
  root.id = 'look';
  document.getElementById('stage').appendChild(root);
  function el(parent, cls, css, text) {
    const e = document.createElement(parent === 'i' ? 'i' : 'div');
    if (cls) e.className = cls;
    if (css) e.style.cssText = css;
    if (text != null) e.textContent = text;
    return e;
  }
  const put = (p, e) => { p.appendChild(e); return e; };
  function crestOf(t, px) {
    if (t.crest) {
      const img = document.createElement('img');
      img.src = t.crest;
      if (px) img.style.height = img.style.width = px + 'px';
      img.style.objectFit = 'contain';
      return img;
    }
    // no crest: the side's colour with its first letter
    const d = el(null, 'disc', 'background:' + t.color + ';color:' + ink(t.color) + (px ? ';width:' + px + 'px;height:' + px + 'px;font-size:' + px * 0.5 + 'px;border-radius:50%;display:flex;align-items:center;justify-content:center' : ''),
      (t.short || t.name || '?').slice(0, 1).toUpperCase());
    return d;
  }
  // the scorer's line: the name, the minute, (og) or (pen), and the assist when it is known
  function scorerInto(p, minColour) {
    put(p, el(null, '', 'display:inline', SCORER));
    const min = String(C.goalMin || '') + (C.goalMark === 'og' || C.goalMark === 'pen' ? ' (' + C.goalMark + ')' : '');
    if (min) {
      const m = put(p, document.createElement('span'));
      m.className = 'min';
      m.textContent = min;
      if (minColour) m.style.color = minColour;
    }
    if (C.assist) {
      const a = put(p, document.createElement('span'));
      a.className = 'ast';
      a.textContent = 'ASSIST ' + String(C.assist);
    }
  }
  // a name made to fit its room: smaller (to 72 %), then the side's short code
  function fit(node, room, code) {
    const base = parseFloat(getComputedStyle(node).fontSize) || 40;
    let size = base;
    while (node.scrollWidth > room && size > base * 0.72) { size -= 1; node.style.fontSize = size + 'px'; }
    if (node.scrollWidth > room && code != null) { node.style.fontSize = base + 'px'; node.textContent = code; }
  }

  // ---- the thirteen in one layout ----
  function buildShared() {
    const R = {};
    const lt = R.lt = put(root, el(null, 'lt look-' + look + (TABM[look] ? ' ' + TABM[look] : '') + (SUBM[look] ? ' ' + SUBM[look] : '')));
    lt.style.setProperty('--hc', HOME.color); lt.style.setProperty('--ac', AWAY.color);
    lt.style.setProperty('--hink', ink(HOME.color)); lt.style.setProperty('--aink', ink(AWAY.color));
    lt.style.setProperty('--hc2l', lighter(HOME.color, 0.18)); lt.style.setProperty('--ac2l', lighter(AWAY.color, 0.18));
    const wrap = put(lt, el(null, 'wrap'));
    const tab = put(wrap, el(null, 'tab'));
    put(tab, el('i', 'tbg'));
    put(tab, el(null, 'tx', '', STATE[KIND]));
    const bar = R.bar = put(wrap, el(null, 'bar'));
    // the sheen inside the bar's ground, so it goes where the ground goes and no further
    put(put(bar, el('i', 'bg')), el('i', 'sheen'));
    if (look === 'pattern') put(bar, el(null, 'pat'));
    const side = (t, home) => {
      const s = put(bar, el(null, 'team ' + (home ? 'home' : 'away')));
      put(s, el('i', 'pbg'));
      const nm = el(null, 'nm');
      const full = put(nm, el(null, 'full', '', t.name));
      put(nm, el(null, 'code', '', t.short));
      const cr = el(null, 'crest');
      put(cr, crestOf(t));
      if (home) { put(s, nm); put(s, cr); } else { put(s, cr); put(s, nm); }
      return { s, nm, full, cr };
    };
    R.home = side(HOME, true);
    const sc = put(bar, el(null, 'score'));
    const digit = (i) => {
      const d = put(sc, el(null, 'dg' + (SIDE === i + 1 ? ' hit' : '')));
      const ticks = TICK >= 0 && SIDE === i + 1;
      put(d, el('i', 'o', '', String(ticks ? PREV[i] : SCORE[i])));
      put(d, el('i', 'n', '', String(SCORE[i])));
      return d;
    };
    R.dh = digit(0);
    put(sc, el(null, 'sep'));
    R.da = digit(1);
    put(sc, el('i', 'flash'));
    R.away = side(AWAY, false);
    if (look === 'pattern') put(bar, el(null, 'pat'));
    if (SCORER) {
      const sub = put(wrap, el(null, 'sub'));
      put(sub, el('i', 'ubg'));
      scorerInto(put(sub, el(null, 'tx')));
    }
    R.fit = () => {
      let short = false;
      for (const s of [R.home, R.away]) {
        const room = s.s.clientWidth - 48 - s.cr.offsetWidth - 18;
        fit(s.full, room, null);
        if (s.full.scrollWidth > room) short = true;
      }
      if (short) lt.classList.add('short');
    };
    return R;
  }

  function drawShared(R, t) {
    const sp = SPEED[look] || 1, d = 0.42 * sp * (LIGHT ? 0.6 : 1), g = 0.12 * sp * (LIGHT ? 0.6 : 1);
    const v = (k) => Math.min(eo((t - k * g) / d), 1 - ei((t - T.out - (2 - k) * g) / d));
    let a = v(0), b = v(1), c = v(2), s = 0, f = 0, p = 0, r = 0;
    if (LIGHT) a = b = c = 1;
    if (SCORER) s = Math.min(eo((t - T.scorer) / (d * 0.9)), 1 - ei((t - T.out + 0.35 * sp) / (d * 0.8)));
    if (TICK >= 0 && t >= TICK) {
      f = Math.exp(-(t - TICK) / 0.22);
      p = t < TICK + 0.35 ? Math.sin(Math.PI * (t - TICK) / 0.35) : 0;
      r = eo((t - TICK) / 0.22);
    }
    const st = R.lt.style;
    st.setProperty('--a', a.toFixed(4)); st.setProperty('--b', b.toFixed(4)); st.setProperty('--c', c.toFixed(4)); st.setProperty('--s', s.toFixed(4));
    st.setProperty('--f', f.toFixed(4)); st.setProperty('--p', p.toFixed(4));
    (SIDE === 2 ? R.da : R.dh).style.setProperty('--r', TICK >= 0 ? r.toFixed(4) : '0');
  }

  // the two drawn part by part: their digits (a goal's from the score before) and their tab's words, set once
  function words2(R) {
    [R.d1, R.d2].forEach((w, i) => {
      const ticks = TICK >= 0 && SIDE === i + 1;
      w.a.textContent = ticks ? PREV[i] : SCORE[i];
      w.b.textContent = SCORE[i];
    });
    const flips = GOAL && C.goalMin && TICK >= 0;
    R.t1.textContent = GOAL ? (flips ? C.goalMin : 'GOAL') : STATE[KIND];
    R.t2.textContent = flips ? 'GOAL' : '';
  }

  // ---- Angled yellow (BT Sport style) ----
  function buildAngled() {
    const g = put(root, el(null, 'look-angled', 'position:absolute;left:0;top:0;width:1920px;height:1080px'));
    const Y = 872, H = 66, R = { Y, H };
    const crestPanel = (x, t, home) => {
      const p = put(g, el(null, 'ab', 'left:' + x + 'px;top:' + Y + 'px;width:92px;height:' + H + 'px'));
      const bg = put(p, el(null, 'fill', 'background:linear-gradient(180deg,#fff,#dfe3ea);transform-origin:' + (home ? '100%' : '0') + ' 50%'));
      const c = put(p, el(null, 'fill cc', 'transform:skewX(16deg)'));
      put(c, crestOf(t, 52));
      return { p, bg, c };
    };
    const nameBar = (x, t, home) => {
      const p = put(g, el(null, 'ab', 'left:' + x + 'px;top:' + Y + 'px;width:300px;height:' + H + 'px;overflow:hidden;transform:skewX(-16deg)'));
      const bg = put(p, el(null, 'fill navy', 'transform-origin:' + (home ? '100%' : '0') + ' 50%'));
      put(bg, el(null, 'ab', 'left:0;right:0;bottom:0;height:6px;background:' + t.color));
      const sw = put(p, el(null, 'ab', 'left:0;top:0;bottom:0;width:70px;opacity:0;background:linear-gradient(90deg,rgba(255,212,0,0),rgba(255,212,0,.95),rgba(255,212,0,0))'));
      const n = put(p, el(null, 'ab', 'top:0;bottom:6px;left:24px;right:24px;display:flex;align-items:center;justify-content:' + (home ? 'flex-end' : 'flex-start') + ';color:#fff;font-size:44px;letter-spacing:1px'));
      const w = put(n, el(null, 'nowrap', '', t.name));
      return { p, bg, sw, n, w, code: t.short };
    };
    R.ch = crestPanel(478, HOME, true); R.ca = crestPanel(1350, AWAY, false);
    R.hb = nameBar(576, HOME, true); R.ab = nameBar(1044, AWAY, false);
    // the score box
    R.box = put(g, el(null, 'ab ycol', 'left:880px;top:' + (Y - 4) + 'px;width:160px;height:' + (H + 8) + 'px;overflow:hidden;transform-origin:50% 50%'));
    R.boxFlash = put(R.box, el(null, 'fill', 'background:#fff;opacity:0'));
    const bi = put(R.box, el(null, 'fill', 'transform:skewX(16deg);color:#0a1022;font-size:60px'));
    const win = (x) => {
      const w = put(bi, el(null, 'ab', 'left:' + (x - 24) + 'px;top:0;width:48px;height:100%;overflow:hidden'));
      return { w, a: put(w, el(null, 'fill cc')), b: put(w, el(null, 'fill cc')) };
    };
    R.d1 = win(44); R.d2 = win(116);
    R.dash = put(bi, el(null, 'ab cc', 'left:66px;top:0;width:28px;height:100%;font-size:44px', '–'));
    R.vs = put(bi, el(null, 'fill cc', 'font-size:46px;font-weight:700', 'v'));
    // the leading edges' streaks
    R.sh = put(g, el(null, 'ab ycol', 'left:872px;top:' + (Y - 6) + 'px;width:8px;height:' + (H + 12) + 'px;opacity:0'));
    R.sa = put(g, el(null, 'ab ycol', 'left:1040px;top:' + (Y - 6) + 'px;width:8px;height:' + (H + 12) + 'px;opacity:0'));
    // the tabs: the competition (its name, plain), then the moment
    const tab = (cls, colour, size) => {
      const p = put(g, el(null, 'ab', 'top:' + (Y - 40) + 'px;height:34px;transform:skewX(-16deg)'));
      const bg = put(p, el(null, 'fill ' + cls, 'transform-origin:0 50%'));
      const tx = put(p, el(null, 'fill', 'transform:skewX(16deg);overflow:hidden;color:' + colour + ';font-size:' + size + 'px;letter-spacing:1px'));
      return { p, bg, tx };
    };
    if (COMP) {
      R.tabD = tab('', '#fff', 26);
      R.tabD.bg.style.background = '#070e22';
      R.tabD.tx.style.fontWeight = '700';
      R.tabD.tx.style.letterSpacing = '2px';
      R.tabD.w = put(R.tabD.tx, el(null, 'fill cc nowrap', '', COMP));
    }
    R.tabY = tab('ycol', '#0a1022', 27);
    R.tabYFlash = put(R.tabY.bg, el(null, 'fill', 'background:#fff;opacity:0'));
    R.t1 = put(R.tabY.tx, el(null, 'fill cc nowrap'));
    R.t2 = put(R.tabY.tx, el(null, 'fill cc nowrap'));
    // the scorer's strip, under the home name, its right end at the score
    if (SCORER) {
      R.sc = put(g, el(null, 'ab', 'right:' + (1920 - 876) + 'px;top:' + (Y + H + 6) + 'px;min-width:264px;height:40px;transform:skewX(-16deg)'));
      R.scBg = put(R.sc, el(null, 'fill', 'background:#070e22;transform-origin:100% 50%'));
      put(R.scBg, el(null, 'ab ycol', 'left:0;top:0;bottom:0;width:14px'));
      R.scTx = put(R.sc, el(null, '', 'position:relative;height:100%;padding:0 16px 0 30px;display:flex;align-items:center;justify-content:flex-end;color:#fff;font-size:30px;font-weight:700;letter-spacing:1px;white-space:nowrap;transform:skewX(16deg)'));
      scorerInto(R.scTx, '#ffd400');
    }
    R.fit = () => {
      for (const b of [R.hb, R.ab]) fit(b.w, 252, b.code);
      // the tabs as wide as their words
      let x = 596;
      if (R.tabD) {
        const w = Math.max(176, R.tabD.w.scrollWidth + 36);
        Object.assign(R.tabD.p.style, { left: x + 'px', width: w + 'px' });
        x += w + 4;
      }
      const words = [GOAL ? (C.goalMin || 'GOAL') : STATE[KIND], 'GOAL'];
      let w = 150;
      for (const s of words) { R.t1.textContent = s; w = Math.max(w, R.t1.scrollWidth + 36); }
      Object.assign(R.tabY.p.style, { left: x + 'px', width: w + 'px' });
      words2(R);
      R.rect = { x: 460, y: Y - 6, w: 1460 - 460, h: H + 12 };
    };
    return R;
  }

  function drawAngled(R, t) {
    const o = t - T.out, k = TICK >= 0 ? t - TICK : -1;
    const boxV = eo(prog(t, 0, 0.16)) * (1 - ei(prog(o, 0.30, 0.44)));
    R.box.style.transform = 'skewX(-16deg) scaleX(' + boxV.toFixed(4) + ') scaleY(' + (0.4 + 0.6 * eo(prog(t, 0, 0.2))).toFixed(4) + ')';
    R.box.style.opacity = boxV > 0.001 ? '1' : '0';
    const bv = eo(prog(t, 0.10, 0.38)) * (1 - ei(prog(o, 0.10, 0.32)));
    R.hb.bg.style.transform = R.ab.bg.style.transform = 'scaleX(' + bv.toFixed(4) + ')';
    const moving = bv > 0.001 && bv < 0.999;
    R.sh.style.opacity = R.sa.style.opacity = moving ? '1' : '0';
    R.sh.style.transform = 'skewX(-16deg) translateX(' + (-bv * 300).toFixed(1) + 'px)';
    R.sa.style.transform = 'skewX(-16deg) translateX(' + (bv * 300).toFixed(1) + 'px)';
    const cv = eo(prog(t, 0.30, 0.46)) * (1 - ei(prog(o, 0.04, 0.16)));
    R.ch.p.style.transform = 'skewX(-16deg) translateX(' + ((1 - cv) * 40).toFixed(1) + 'px)';
    R.ca.p.style.transform = 'skewX(-16deg) translateX(' + (-(1 - cv) * 40).toFixed(1) + 'px)';
    R.ch.bg.style.transform = R.ca.bg.style.transform = 'scaleX(' + cv.toFixed(4) + ')';
    R.ch.c.style.opacity = R.ca.c.style.opacity = cl(cv * 1.4 - 0.4).toFixed(4);
    const nv = eo(prog(t, 0.34, 0.50)) * (1 - prog(o, 0, 0.08));
    R.hb.n.style.opacity = R.ab.n.style.opacity = nv.toFixed(4);
    R.hb.n.style.transform = 'skewX(16deg) translateX(' + ((1 - nv) * 30).toFixed(1) + 'px)';
    R.ab.n.style.transform = 'skewX(16deg) translateX(' + (-(1 - nv) * 30).toFixed(1) + 'px)';
    // the score (kick-off: v)
    const dv = eo(prog(t, 0.20, 0.40)), dOut = prog(o, 0, 0.08);
    const showScore = KIND !== 'kickoff';
    R.vs.style.opacity = showScore ? '0' : (1 - dOut).toFixed(4);
    R.vs.style.transform = 'translateY(' + ((1 - dv) * 100).toFixed(1) + '%)';
    R.dash.style.opacity = showScore ? (dv * (1 - dOut)).toFixed(4) : '0';
    const setWin = (w, i) => {
      w.w.style.opacity = showScore ? '1' : '0';
      if (!showScore) return;
      const ticks = TICK >= 0 && SIDE === i + 1;
      let ay = (1 - dv) * 100, by = 100;
      if (ticks && k >= 0) { ay = -ei(prog(k, 0, 0.18)) * 100; by = (1 - eo(prog(k, 0.10, 0.30))) * 100; }
      w.a.style.transform = 'translateY(' + ay.toFixed(1) + '%)'; w.b.style.transform = 'translateY(' + by.toFixed(1) + '%)';
      w.a.style.opacity = w.b.style.opacity = (1 - dOut).toFixed(4);
    };
    setWin(R.d1, 0); setWin(R.d2, 1);
    R.boxFlash.style.opacity = k >= 0 && k < 0.08 ? '1' : '0';
    // the sweep along the scoring side's bar on the tick
    for (const [b, s] of [[R.hb, 1], [R.ab, 2]]) {
      const on = SIDE === s && k >= 0.05 && k < 0.40;
      b.sw.style.opacity = on ? '1' : '0';
      const x = s === 1 ? 300 - eo(prog(k, 0.05, 0.40)) * 380 : -70 + eo(prog(k, 0.05, 0.40)) * 380;
      b.sw.style.transform = 'translateX(' + x.toFixed(1) + 'px)';
    }
    // the tabs
    const tv = eo(prog(t, 0.45, 0.60)) * (1 - ei(prog(o, 0, 0.10)));
    const tv2 = eo(prog(t, 0.52, 0.66)) * (1 - ei(prog(o, 0, 0.08)));
    if (R.tabD) { R.tabD.bg.style.transform = 'scaleX(' + tv.toFixed(4) + ')'; R.tabD.tx.style.opacity = cl(tv * 1.5 - 0.5).toFixed(4); }
    R.tabY.bg.style.transform = 'scaleX(' + tv2.toFixed(4) + ')';
    R.tabY.tx.style.opacity = cl(tv2 * 1.5 - 0.5).toFixed(4);
    // a goal's tab: its minute, turning to GOAL on the tick
    const flips = GOAL && C.goalMin && TICK >= 0;
    let t1y = 0, t2y = 100;
    if (flips && k >= 0) { t1y = -ei(prog(k, 0.06, 0.20)) * 100; t2y = (1 - eo(prog(k, 0.14, 0.30))) * 100; }
    R.t1.style.transform = 'translateY(' + t1y.toFixed(1) + '%)'; R.t2.style.transform = 'translateY(' + t2y.toFixed(1) + '%)';
    R.tabYFlash.style.opacity = k >= 0.14 && k < 0.22 ? '1' : '0';
    if (R.sc) {
      const sv = eo(prog(t, T.scorer, T.scorer + 0.26)) * (1 - ei(prog(o, 0, 0.12)));
      R.scBg.style.transform = 'scaleX(' + sv.toFixed(4) + ')';
      R.scTx.style.opacity = cl(sv * 1.6 - 0.6).toFixed(4);
      R.sc.style.opacity = sv > 0.001 ? '1' : '0';
    }
  }

  // ---- Glossy red (ESPN style) ----
  function buildGlossy() {
    const g = put(root, el(null, 'look-glossy', 'position:absolute;left:0;top:0;width:1920px;height:1080px;perspective:1500px;perspective-origin:960px 880px'));
    const Y = 868, H = 64, R = { panels: [] };
    // a sheen in a clip of its own (a turned panel's own overflow does not hold a moving layer in)
    const sheen = (p, x) => { const s = put(put(p, el(null, 'fill', 'overflow:hidden')), el(null, 'sh')); R.panels.push({ p, s, x }); return s; };
    const crestPanel = (x, t, outerLeft) => {
      const poly = outerLeft ? 'polygon(22px 0,100% 0,100% 100%,0 100%)' : 'polygon(0 0,calc(100% - 22px) 0,100% 100%,0 100%)';
      const p = put(g, el(null, 'ab char cc bf', 'left:' + x + 'px;top:' + Y + 'px;width:92px;height:' + H + 'px;overflow:hidden;clip-path:' + poly + ';transform-origin:' + (outerLeft ? '100%' : '0') + ' 50%'));
      put(p, el(null, 'ab', 'top:0;bottom:0;' + (outerLeft ? 'right' : 'left') + ':0;width:6px;background:' + t.color));
      const c = put(p, el(null, 'cc', 'width:54px;height:54px;margin-' + (outerLeft ? 'left' : 'right') + ':16px;filter:drop-shadow(0 2px 2px rgba(0,0,0,.6))'));
      put(c, crestOf(t, 50));
      sheen(p, x);
      return p;
    };
    const nameBar = (x, t, home) => {
      const p = put(g, el(null, 'ab red bf', 'left:' + x + 'px;top:' + Y + 'px;width:350px;height:' + H + 'px;overflow:hidden;transform-origin:' + (home ? '100%' : '0') + ' 50%'));
      const n = put(p, el(null, 'ab', 'top:0;bottom:0;left:22px;right:22px;display:flex;align-items:center;justify-content:' + (home ? 'flex-end' : 'flex-start') + ';color:#fff;font-size:40px;letter-spacing:1px;text-shadow:0 2px 3px rgba(0,0,0,.55)'));
      const w = put(n, el(null, 'nowrap', '', t.name));
      sheen(p, x);
      return { p, n, w, code: t.short };
    };
    R.ch = crestPanel(418, HOME, true); R.ca = crestPanel(1410, AWAY, false);
    R.hb = nameBar(512, HOME, true); R.ab = nameBar(1058, AWAY, false);
    R.box = put(g, el(null, 'ab blk bf', 'left:866px;top:' + (Y - 3) + 'px;width:188px;height:' + (H + 6) + 'px;transform-origin:50% 50%;perspective:400px'));
    // the box's glow on the tick (its own layer: only its opacity changes)
    R.glow = put(R.box, el(null, 'fill', 'opacity:0;box-shadow:0 0 0 2px #e2132b,0 0 26px 6px rgba(226,19,43,.8)'));
    const flip = (x) => {
      const w = put(R.box, el(null, 'ab', 'left:' + (x - 30) + 'px;top:0;width:60px;height:100%;color:#fff;font-size:52px;font-weight:700'));
      return { w, a: put(w, el(null, 'fill cc bf', 'transform-origin:50% 50%')), b: put(w, el(null, 'fill cc bf', 'transform-origin:50% 50%')) };
    };
    R.d1 = flip(52); R.d2 = flip(136);
    R.dash = put(R.box, el(null, 'ab', 'left:84px;top:32px;width:20px;height:6px;background:#e2132b'));
    R.vs = put(R.box, el(null, 'fill cc', 'color:#fff;font-size:42px;font-weight:500', 'v'));
    sheen(R.box, 866);
    // the tab: the competition (plain) and the moment, centred over the score
    R.tab = put(g, el(null, 'ab bf', 'top:' + (Y - 38) + 'px;height:34px;transform-origin:50% 100%'));
    R.tabL = put(R.tab, el(null, 'ab char cc nowrap', 'left:0;top:0;height:100%;clip-path:polygon(16px 0,100% 0,100% 100%,0 100%);color:#fff;font-size:21px;letter-spacing:2px;padding:0 20px', COMP));
    R.tabR = put(R.tab, el(null, 'ab', 'top:0;height:100%;clip-path:polygon(0 0,calc(100% - 16px) 0,100% 100%,0 100%);background:linear-gradient(180deg,#fff,#d9dadd);perspective:300px;color:#111;font-size:22px;letter-spacing:1px'));
    R.t1 = put(R.tabR, el(null, 'fill cc bf nowrap')); R.t2 = put(R.tabR, el(null, 'fill cc bf nowrap'));
    R.tabLine = put(R.tab, el(null, 'ab', 'left:16px;right:16px;bottom:0;height:3px;background:#e2132b'));
    if (SCORER) {
      R.sc = put(g, el(null, 'ab char bf', 'right:' + (1920 - 862) + 'px;top:' + (Y + H + 4) + 'px;min-width:310px;height:40px;transform-origin:50% 0;overflow:hidden'));
      put(R.sc, el(null, 'ab red', 'left:0;top:0;bottom:0;width:14px'));
      const tx = put(R.sc, el(null, '', 'position:relative;height:100%;padding:0 18px 0 28px;display:flex;align-items:center;justify-content:flex-end;color:#fff;font-size:24px;letter-spacing:1px;white-space:nowrap'));
      scorerInto(tx, '#ff5a66');
    }
    R.fit = () => {
      for (const b of [R.hb, R.ab]) fit(b.w, 306, b.code);
      const words = [GOAL ? (C.goalMin || 'GOAL') : STATE[KIND], 'GOAL'];
      let wr = 200;
      for (const s of words) { R.t1.textContent = s; wr = Math.max(wr, R.t1.scrollWidth + 40); }
      const wl = COMP ? Math.max(200, R.tabL.scrollWidth + 4) : 0;
      R.tabL.style.width = wl + 'px';
      R.tabL.style.display = COMP ? '' : 'none';
      Object.assign(R.tabR.style, { left: wl + 'px', width: wr + 'px' });
      Object.assign(R.tab.style, { left: (960 - (wl + wr) / 2) + 'px', width: (wl + wr) + 'px' });
      words2(R);
      R.rect = { x: 410, y: Y - 4, w: 1510 - 410, h: H + 8 };
    };
    return R;
  }

  function drawGlossy(R, t) {
    const o = t - T.out, k = TICK >= 0 ? t - TICK : -1;
    const show = (e, on) => { e.style.opacity = on ? '1' : '0'; };
    // the score box flips in on X, out the same way
    const bIn = prog(t, 0, 0.32), bOut = prog(o, 0.24, 0.42);
    const boxA = bOut > 0 ? ei(bOut) * 90 : (1 - eob(bIn)) * -90;
    R.box.style.transform = 'rotateX(' + boxA.toFixed(2) + 'deg)';
    show(R.box, bIn > 0 && bOut < 1);
    const glow = k >= 0 ? Math.max(0, Math.sin(Math.PI * prog(k, 0, 0.6))) : 0;
    R.glow.style.opacity = glow.toFixed(4);
    // the name bars swing out from behind the box on Y, then the crest panels
    const sIn = prog(t, 0.16, 0.48), sOut = prog(o, 0.10, 0.28);
    const sa = sOut > 0 ? ei(sOut) * 92 : (1 - eob(sIn)) * 92;
    R.hb.p.style.transform = 'rotateY(' + (-sa).toFixed(2) + 'deg)'; R.ab.p.style.transform = 'rotateY(' + sa.toFixed(2) + 'deg)';
    show(R.hb.p, sIn > 0 && sOut < 1); show(R.ab.p, sIn > 0 && sOut < 1);
    const cIn = prog(t, 0.34, 0.56), cOut = prog(o, 0.04, 0.18);
    const ca = cOut > 0 ? ei(cOut) * 92 : (1 - eob(cIn)) * 92;
    R.ch.style.transform = 'rotateY(' + (-ca).toFixed(2) + 'deg)'; R.ca.style.transform = 'rotateY(' + ca.toFixed(2) + 'deg)';
    show(R.ch, cIn > 0 && cOut < 1); show(R.ca, cIn > 0 && cOut < 1);
    const nv = prog(t, 0.40, 0.56) * (1 - prog(o, 0, 0.08));
    R.hb.n.style.opacity = R.ab.n.style.opacity = nv.toFixed(4);
    R.hb.n.style.transform = R.ab.n.style.transform = 'scale(' + (0.9 + 0.1 * eo(nv)).toFixed(4) + ')';
    const showScore = KIND !== 'kickoff', dv = prog(t, 0.18, 0.34) * (1 - prog(o, 0, 0.10));
    R.vs.style.opacity = showScore ? '0' : dv.toFixed(4);
    R.dash.style.opacity = showScore ? dv.toFixed(4) : '0';
    const setFlip = (w, i) => {
      w.w.style.opacity = showScore ? '1' : '0';
      if (!showScore) return;
      const ticks = TICK >= 0 && SIDE === i + 1;
      let aa = 0, ba = -90;
      if (ticks && k >= 0) { aa = ei(prog(k, 0, 0.14)) * 90; ba = k < 0.14 ? -90 : -(1 - eob(prog(k, 0.14, 0.34))) * 90; }
      w.a.style.transform = 'rotateX(' + aa.toFixed(2) + 'deg)'; w.b.style.transform = 'rotateX(' + ba.toFixed(2) + 'deg)';
      w.a.style.opacity = aa < 89.9 ? dv.toFixed(4) : '0'; w.b.style.opacity = ba > -89.9 ? dv.toFixed(4) : '0';
    };
    setFlip(R.d1, 0); setFlip(R.d2, 1);
    // the tab flips down from its bottom edge; a goal's minute flips to GOAL on the tick
    const tIn = prog(t, 0.46, 0.68), tOut = prog(o, 0, 0.14);
    const ta = tOut > 0 ? -ei(tOut) * 90 : (1 - eob(tIn)) * 90;
    R.tab.style.transform = 'rotateX(' + ta.toFixed(2) + 'deg)'; show(R.tab, tIn > 0 && tOut < 1);
    const flips = GOAL && C.goalMin && TICK >= 0;
    let a1 = 0, a2 = -90;
    if (flips && k >= 0) { a1 = ei(prog(k, 0.08, 0.2)) * 90; a2 = k < 0.2 ? -90 : -(1 - eob(prog(k, 0.2, 0.38))) * 90; }
    R.t1.style.transform = 'rotateX(' + a1.toFixed(2) + 'deg)'; R.t2.style.transform = 'rotateX(' + a2.toFixed(2) + 'deg)';
    show(R.t1, a1 < 89.9); show(R.t2, a2 > -89.9);
    if (R.sc) {
      const qIn = prog(t, T.scorer, T.scorer + 0.32), qOut = prog(o, 0, 0.14);
      const qa = qOut > 0 ? ei(qOut) * 90 : (1 - eob(qIn)) * -90;
      R.sc.style.transform = 'rotateX(' + qa.toFixed(2) + 'deg)'; show(R.sc, qIn > 0 && qOut < 1);
    }
    // the sheen: once after the build, fast on the way out, and across the scoring side's bar and the box on the tick
    let sx = null, only = null;
    const p1 = prog(t, 0.62, 1.02);
    if (p1 > 0 && p1 < 1) sx = 330 + eo(p1) * 1300;
    if (o >= 0 && o < 0.2) sx = 330 + prog(o, 0, 0.2) * 1300;
    if (k >= 0.04 && k < 0.44) {
      const q = eo(prog(k, 0.04, 0.44));
      sx = SIDE === 2 ? 860 + q * 620 : 1060 - q * 620;
      only = [SIDE === 2 ? R.ab.p : R.hb.p, R.box];
    }
    for (const pn of R.panels) {
      const on = sx != null && (!only || only.indexOf(pn.p) >= 0);
      pn.s.style.opacity = on ? '1' : '0';
      if (on) pn.s.style.transform = 'translateX(' + (sx - pn.x - 75).toFixed(1) + 'px)';
    }
  }

  const R = look === 'angled' ? buildAngled() : look === 'glossy' ? buildGlossy() : buildShared();
  const drawLook = look === 'angled' ? drawAngled : look === 'glossy' ? drawGlossy : drawShared;
  // in lighter motion the two drawn part by part stand as they are once in (from SETTLED to the close) and the whole
  // fades; the shared layout keeps its parts open itself (drawShared)
  const SETTLED = 1.1;

  window.LOOK = {
    look, kind: KIND,
    times: { tick: TICK, scorer: SCORER ? T.scorer : -1, out: T.out, end: T.end },
    draw(t) {
      if (LIGHT) {
        // still in the open and the close; the tick and the scorer's line play in between
        drawLook(R, PARTS ? Math.max(SETTLED, Math.min(t, T.out)) : t);
        root.style.opacity = Math.min(eo(t / FADE), 1 - ei((t - T.out) / FADE)).toFixed(4);
      } else {
        drawLook(R, t);
      }
    },
    // the bar on the 1920 x 1080 stage, for the hand-back into the board's place
    rect() {
      if (R.rect) return R.rect;
      const s = root.getBoundingClientRect(), b = R.bar.getBoundingClientRect(), k = s.width / 1920 || 1;
      return { x: (b.left - s.left) / k, y: (b.top - s.top) / k, w: b.width / k, h: b.height / k };
    },
  };

  const images = Array.prototype.slice.call(root.querySelectorAll('img'));
  Promise.all([document.fonts ? document.fonts.ready : Promise.resolve()].concat(images.map((i) => (i.decode ? i.decode().catch(() => 0) : 0))))
    .then(() => {
      try { R.fit(); } catch (e) { if (window.BX) BX.log('fit: ' + e); }
      window.LOOK.draw(0);
      if (window.onBroadcastReady) window.onBroadcastReady();
    })
    .catch((e) => { if (window.onBroadcastFailed) window.onBroadcastFailed(e); });
})();
