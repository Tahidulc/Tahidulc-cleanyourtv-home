// The full-time lower thirds (FullTime.page gives it its settings): the league table around both clubs (position, the
// places moved, club and crest, played, goal difference, points), then the match's stats as split bars and numbers in the
// two clubs' colours. Each rises from the bottom of the picture, stays about twelve seconds (cfg.seq: kind, at, show, out in
// ms) and slides down. Solid colours only: no stripes, gradients or sheens. window.FT.build(cfg) makes the elements,
// window.FT.draw(ms) places everything at a time: the same function the app's run and the previews use.
(function () {
  const IN = 700;                       // the rise, ms
  const clamp = (x, a, b) => Math.max(a, Math.min(b, x));
  const easeOut = (p) => 1 - Math.pow(1 - p, 3);
  const easeIn = (p) => p * p * p;
  const hexOk = (h, d) => (/^#[0-9a-f]{6}$/i.test(h || '') ? h : d);
  const lum = (h) => {
    const c = [1, 3, 5].map((i) => parseInt(h.substr(i, 2), 16) / 255).map((v) => (v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4)));
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
  };
  // The skin (cfg.skin: the chosen scoreboard look's tokens, FullTimeSkin): the page as it was when there is none.
  const DEFAULT_SKIN = { id: 'default', font: 'Outfit', weight: 600, radius: 0, ground: '#0B1736', row: '#16295A', head: '#0B1736', tab: '#FFD43B',
    accent: '#FFD43B', split: false, mark: false, kits: false, grad: false, enter: 'rise' };
  let SK = DEFAULT_SKIN, PAL = null;
  // The Sky look (cfg.sky: SkyTable's colours for the competition, {top, foot, lit}), as the live table's pop-up and the
  // Sports pages draw it; null: the skin's own table.
  let SKY = null;
  const skyOf = (cfg) => {
    const s = cfg && cfg.sky;
    if (!s || !/^#[0-9a-f]{6}$/i.test(s.top || '') || !/^#[0-9a-f]{6}$/i.test(s.foot || '')) return null;
    return { top: s.top, foot: s.foot, lit: hexOk(s.lit, s.foot) };
  };
  // the text on a ground: white or near-black by WCAG contrast (at least 4.5:1), a soft shade behind it on a mid-tone (ink.js);
  // a look's own preferred ink (the LED's amber) where it reads
  const pickInk = (bg) => {
    const p = INK.pick(bg);
    return SK.prefer && INK.worst(SK.prefer, [].concat(bg)) >= INK.MIN ? { ink: SK.prefer, scrim: null, ratio: p.ratio } : p;
  };
  const ink = (bg) => pickInk(bg).ink;
  const shade = (e, bg) => {
    const p = pickInk(bg);
    e.style.color = p.ink;
    if (p.scrim) { e.style.background = INK.css(p.scrim); e.style.borderRadius = '8px'; }
    return p;
  };
  const dist = (a, b) => ['1', '3', '5'].reduce((s, _, i) => s + Math.abs(parseInt(a.substr(1 + 2 * i, 2), 16) - parseInt(b.substr(1 + 2 * i, 2), 16)), 0);
  const el = (tag, cls, text) => {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  };
  const up = (s) => String(s == null ? '' : s).toUpperCase();

  let segs = [], len = 0;

  // A club's crest bare (no disc, ring or plate behind it); on a club-coloured row, where it might sink into the colour, a soft glow
  // round its own shape in the opposite of the row's ink. No crest: the club's code on its own, no circle.
  function crest(src, name, colour, glow) {
    if (src) {
      const i = el('img', 'crest');
      i.src = src;
      i.alt = '';
      if (glow) i.style.filter = 'drop-shadow(0 0 2px ' + glow + ')';
      return i;
    }
    const c = el('div', 'code', up(name).replace(/[^A-Z]/g, '').slice(0, 3));
    c.style.color = ink(colour);
    return c;
  }

  // A logo drawn from a wordmark (wide: the Premier League's, La Liga's) already says the competition's name; one that is an
  // emblem alone (squarish) has the name set beside it. The wording is never twice, nothing else is in the header.
  const WORDMARK_ASPECT = 1.7;
  // Pure: what the header holds: its logo, and its name (never both saying it: a wordmark logo is the name);
  // name null where the logo's shape is not known yet (the page decides when the picture has loaded).
  function headerPlan(cfg) {
    const hasLogo = !!cfg.compLogo, name = !!cfg.compName;
    if (!hasLogo) return { logo: false, name };
    if (cfg.compLogoAspect != null) return { logo: true, name: name && !(cfg.compLogoAspect >= WORDMARK_ASPECT) };
    return { logo: true, name: null };
  }

  function header(cfg) {
    const h = el('div', 'hd');
    if (SK.split) h.classList.add('split');
    const plan = headerPlan(cfg);
    const comp = el('div', 'comp');
    let named = false;
    const addName = () => {
      if (named || !cfg.compName) return;
      named = true;
      const nm = el('span', 'cn', cfg.compName);
      if (PAL && PAL.scrim.head) { nm.style.background = INK.css(PAL.scrim.head); nm.style.padding = '2px 12px'; nm.style.borderRadius = '8px'; }
      comp.appendChild(nm);
    };
    if (plan.logo) {
      const i = el('img', 'lg');
      i.src = cfg.compLogo;
      i.alt = cfg.compName || '';
      comp.appendChild(i);
      if (plan.name === null) {
        const decide = () => { if (i.naturalWidth / Math.max(1, i.naturalHeight) < WORDMARK_ASPECT) addName(); };
        if (i.complete && i.naturalWidth) decide(); else i.addEventListener('load', decide);
      }
    }
    if (plan.name) addName();
    h.appendChild(comp);
    return h;
  }

  function table(cfg, colours) {
    const lt = el('div', 'lt');
    const sky = SKY;
    if (sky) lt.classList.add('sky');
    lt.appendChild(header(cfg));
    const cols = el('div', 'cols');
    if (sky) {
      // the Sky look's heads: the crest's strip, the mark, the place, the move, the club, then Pld, Pts and Gd
      ['', '', '', '', '', 'Pld', 'Pts', 'Gd'].forEach((t, i) => cols.appendChild(el('div', i === 4 ? 'nm' : i >= 5 ? 'r' : 'c', t)));
    } else {
      ['', '', '', '', 'Pld', 'GD', 'Pts'].forEach((t, i) => {
        const c = el('div', i === 3 ? 'nm' : i >= 4 ? 'r' : 'c', t);
        cols.appendChild(c);
      });
    }
    lt.appendChild(cols);
    const rows = [], moves = [];
    let prevZone = null, n = 0;
    (cfg.table || []).forEach((r) => {
      if (r.gap) {
        lt.appendChild(el('div', 'row gap'));
        prevZone = null;
        return;
      }
      // a dashed line between zones (the Champions League places, the Europa League's, relegation), where the zones are known
      const line = prevZone != null && r.zone != null && r.zone !== prevZone;
      prevZone = r.zone != null ? r.zone : null;
      if (sky) {
        // the Sky look: the crest on the white strip, a mark, the place (its move after a result), the club, Pld, Pts, Gd;
        // the match's two clubs white rows in the competition's colour, the rest white words over the body
        const row = el('div', 'row' + (r.side ? ' me' : '') + (line ? ' zl' : ''));
        if (r.side) { row.style.background = '#FFFFFF'; row.style.color = sky.lit; }
        const strip = el('div', 'strip');
        strip.appendChild(crest(r.crest, r.name, '#F4F6FA'));
        row.appendChild(strip);
        row.appendChild(el('div', 'mk', '\u203A'));
        const posCell = el('div', 'c', r.pos);
        row.appendChild(posCell);
        const mv = el('div', 'mv');
        const m = el('span', r.moved > 0 ? 'up' : r.moved < 0 ? 'dn' : '', r.bpos != null && !r.moved ? '=' : r.move);
        mv.appendChild(m);
        row.appendChild(mv);
        row.appendChild(el('div', 'nm', r.name));
        const pCell = el('div', 'r', r.p), ptsCell = el('div', 'r', r.pts), gdCell = el('div', 'r', r.gd);
        row.appendChild(pCell);
        row.appendChild(ptsCell);
        row.appendChild(gdCell);
        lt.appendChild(row);
        rows.push(row);
        if (r.bpos != null) moves.push({ row, r, posCell, m, pCell, gdCell, ptsCell });
        return;
      }
      const row = el('div', 'row' + (r.side ? ' me' : n % 2 ? ' alt' : '') + (line ? ' zl' : ''));
      n++;
      const bg = r.side === 1 ? colours.h : r.side === 2 ? colours.a : null;
      if (bg) {
        row.style.background = bg;
        row.style.color = ink(bg);
      }
      const rowG = SK.panelTop ? [SK.panelTop, SK.panelFoot] : SK.row;
      const cell = (e) => { shade(e, bg || rowG); return e; };
      const posCell = cell(el('div', 'c', r.pos));
      row.appendChild(posCell);
      const mv = el('div', 'mv');
      // after a result: an arrow with the places moved, or a quiet "=" where nothing moved (r.bpos: the table before it is known)
      const m = el('span', r.moved > 0 ? 'up' : r.moved < 0 ? 'dn' : '', r.bpos != null && !r.moved ? '=' : r.move);
      mv.appendChild(m);
      row.appendChild(mv);
      // a lit row's crest bare, a soft glow round its shape so it never sinks into the club's own colour
      if (bg) {
        const plate = el('div', 'plate');
        plate.appendChild(crest(r.crest, r.name, bg, ink(bg) === INK.WHITE ? 'rgba(255,255,255,.85)' : 'rgba(11,16,32,.6)'));
        row.appendChild(plate);
      } else {
        row.appendChild(crest(r.crest, r.name, '#2B4486'));
      }
      row.appendChild(cell(el('div', 'nm', r.name)));
      const pCell = cell(el('div', 'r soft', r.p)), gdCell = cell(el('div', 'r soft', r.gd)), ptsCell = cell(el('div', 'r pts', r.pts));
      row.appendChild(pCell);
      row.appendChild(gdCell);
      row.appendChild(ptsCell);
      lt.appendChild(row);
      rows.push(row);
      if (r.bpos != null) moves.push({ row, r, posCell, m, pCell, gdCell, ptsCell });
    });
    return { el: lt, items: rows, bars: null, moves: moves.length ? moves : null };
  }

  function stats(cfg, colours) {
    const lt = el('div', 'lt');
    lt.appendChild(header(cfg));
    const band = el('div', 'band');
    [['h', cfg.home], ['a', cfg.away]].forEach((p, k) => {
      const t = el('div', 't ' + p[0]);
      t.style.background = colours[p[0]];
      t.style.color = ink(colours[p[0]]);
      const nm = el('span', '', up(p[1].name || p[1].short));
      shade(nm, colours[p[0]]);
      if (nm.style.background) nm.style.padding = '2px 12px';
      if (k === 0) { t.appendChild(nm); t.appendChild(crest(p[1].crest, p[1].short, ink(colours[p[0]]))); }
      else { t.appendChild(crest(p[1].crest, p[1].short, ink(colours[p[0]]))); t.appendChild(nm); }
      if (k === 1) band.appendChild(el('div', 's', (cfg.score || [0, 0])[0] + ' – ' + (cfg.score || [0, 0])[1]));
      band.appendChild(t);
    });
    // the score sits between the clubs (the loop above put it before the away block)
    lt.appendChild(band);
    const grid = el('div', 'grid');
    const colA = el('div', 'col'), colB = el('div', 'col');
    grid.appendChild(colA);
    grid.appendChild(colB);
    const all = cfg.stats || [];
    // the cards take a line of their own across the foot; the rest in two columns
    const list = all.filter((x) => x.kind !== 'cards').concat(all.filter((x) => x.kind === 'cards'));
    const items = [], bars = [];
    let wide = null;
    const half = Math.ceil(all.filter((x) => x.kind !== 'cards').length / 2);
    list.forEach((s, i) => {
      const st = el('div', 'st');
      st.appendChild(el('div', 'lab', s.label));
      const ln = el('div', 'ln');
      if (s.kind === 'cards') {
        ln.className = 'ln cards';
        const side = (n, red) => {
          const c = el('div', 'chips');
          const y = el('span');
          y.appendChild(el('b', 'y'));
          y.appendChild(document.createTextNode(String(n)));
          c.appendChild(y);
          if (all.some((x) => x.kind === 'cards' && (x.hr > 0 || x.ar > 0))) {
            const r = el('span');
            r.appendChild(el('b', 'rd'));
            r.appendChild(document.createTextNode(String(red)));
            c.appendChild(r);
          }
          return c;
        };
        ln.appendChild(side(s.ht, s.hr));
        ln.appendChild(side(s.at, s.ar));
      } else {
        const lead = s.h === s.a ? 0 : s.h > s.a ? 1 : 2;
        const hv = el('div', 'v l' + (lead === 2 ? ' trail' : ''), s.ht);
        const av = el('div', 'v' + (lead === 1 ? ' trail' : ''), s.at);
        const bar = el('div', 'bar');
        const bh = el('i'), ba = el('i');
        bh.style.background = colours.h;
        ba.style.background = colours.a;
        bar.appendChild(bh);
        bar.appendChild(ba);
        ln.appendChild(hv);
        ln.appendChild(bar);
        ln.appendChild(av);
        bars.push({ bh, ba, share: clamp(s.share == null ? 0.5 : s.share, 0.04, 0.96), from: items.length, i });
      }
      st.appendChild(ln);
      if (s.kind === 'cards') { st.className = 'st wide'; wide = st; } else (i < half ? colA : colB).appendChild(st);
      items.push(st);
    });
    lt.appendChild(grid);
    if (wide) lt.appendChild(wide);
    return { el: lt, items, bars };
  }

  // The skin's tokens on the stage: its typeface, radius, grounds and every text colour chosen by contrast (INK.palette).
  function applySkin(stage, cfg, colours) {
    SK = Object.assign({}, DEFAULT_SKIN, cfg.skin || {});
    // the Sky look: both boxes in the competition's own two colours, square, in the geometric face with white words (the
    // skin's typeface, corners and grounds set aside for it; how the box comes in kept)
    SKY = skyOf(cfg);
    if (SKY) {
      SK = Object.assign(SK, { font: 'Outfit', weight: 600, radius: 0, split: false, grad: false, prefer: null,
        panelTop: SKY.top, panelFoot: SKY.foot, row: SKY.top, ground: SKY.foot, head: SKY.top });
    }
    PAL = INK.palette(SK, colours.h, colours.a);
    const v = (k, x) => stage.style.setProperty(k, x);
    const fam = { Outfit: "'Outfit'", Montserrat: "'Montserrat'", BarlowCondensed: "'BarlowCondensed'", BarlowSemi: "'BarlowSemi'", Inter: "'Inter'", Rubik: "'Rubik'", mono: 'ui-monospace, Menlo, monospace' };
    v('--font', fam[SK.font] || fam.Outfit);
    v('--w', String(SK.weight));
    v('--r', SK.radius + 'px');
    v('--gap', SK.radius > 8 ? '6px' : '3px');
    v('--plate-r', SK.kits ? '24%' : SK.radius > 8 ? '30%' : '50%');
    v('--ground', SK.ground); v('--row', SK.row); v('--head', SK.head);
    v('--ptop', SK.panelTop || SK.row); v('--pfoot', SK.panelFoot || SK.ground);
    // the box: softly rounded whatever the skin's own corners, the same for the table and the stats
    v('--pr', (SKY ? 0 : Math.max(16, SK.radius)) + 'px');
    if (SKY) { v('--skytop', SKY.top); v('--skyfoot', SKY.foot); v('--skylit', SKY.lit); }
    const rowsN = Math.max(cfg.boxRows || 7, (cfg.table || []).length);
    v('--boxh', (76 + 22 + rowsN * 31 + 10 + 16) + 'px');
    v('--tint', PAL.inkRow === INK.WHITE || INK.lum(PAL.inkRow) > 0.5 ? 'rgba(255,255,255,.06)' : 'rgba(0,0,0,.07)');
    v('--ink', PAL.ink); v('--ink-row', PAL.inkRow); v('--ink-head', PAL.inkHead);
    v('--dim', PAL.dim); v('--dim-row', PAL.dimRow); v('--dim-head', PAL.dimHead);
    // the page as it was keeps its own blue-greys (they read: 6.9, 7.3, 11 to 1)
    if (SK.id === 'default') { v('--dim', '#8FA0C8'); v('--dim-row', '#AEBBD8'); v('--dim-head', '#C9D3EC'); }
    v('--tab', SK.tab); v('--tab-ink', PAL.tabInk); v('--accent', SK.accent);
    v('--up', PAL.up); v('--dn', PAL.dn);
    v('--ha', colours.h); v('--hb', colours.a);
    // the Sky look's logo in white: the app's white logo where it made one, else the logo whitened by its shape
    stage.className = (SK.grad ? 'grad' : '') + (SKY && !cfg.compLogoWhite ? ' whiten' : '');
  }

  // ---- the places changing, after a result ------------------------------------------------------------------------------
  // The table as it stood before the result for about a second, then the rows that moved slide to their new places (a FLIP:
  // transforms and opacity only, each row set down in its new place and moved back by how far it has to go), the played,
  // goal difference and points ticking up, each club that moved with its arrow fading in beside its position. Lite (flat):
  // no sliding, a short crossfade with the arrows.
  // The family's tab swish as the box comes in and as it goes out, once each (never per row): when the run starts, and when
  // its last part begins to go. cfg.sound false (the board's swish switched off) or a still: none. BroadcastView scales it.
  let plan = null, swIn = false, swOut = false;
  function planSound(cfg) {
    const sq = cfg.seq || [];
    plan = cfg.sound === false || cfg.freeze != null || !sq.length ? null
      : (cfg.swish && cfg.swish.length === 2 ? cfg.swish : [sq[0].at, sq[sq.length - 1].at + sq[sq.length - 1].show]);
    swIn = swOut = false;
  }
  function soundStep(ms) {
    const out = [];
    if (!plan) return out;
    if (!swIn && ms >= plan[0]) { swIn = true; out.push('swish-tab'); }
    if (!swOut && ms >= plan[1]) { swOut = true; out.push('swish-tab'); }
    return out;
  }

  const MOVE_AT = 2100, MOVE_MS = 1200, MOVE_LITE_MS = 600;
  const signed = (n) => (n > 0 ? '+' + n : String(n));
  const tick = (a, b, e) => Math.round(a + (b - a) * e);
  function animateMoves(s, t) {
    const lite = document.documentElement.classList.contains('flat');
    const dur = lite ? MOVE_LITE_MS : MOVE_MS;
    const p = clamp((t - MOVE_AT) / dur, 0, 1), e = lite ? p : 1 - Math.pow(1 - p, 3);
    if (s.step == null) {
      const rs = s.moves.map((m) => m.row);
      s.step = rs.length > 1 ? Math.abs(rs[1].offsetTop - rs[0].offsetTop) || 43 : 43;
    }
    s.moves.forEach((m) => {
      const r = m.r;
      const x = m.row._x || 0;
      // FLIP: the row is in its new place; it starts as far from it as the place it was in
      const y = lite ? 0 : (r.bpos - r.pos) * s.step * (1 - e);
      m.row.style.transform = 'translate(' + x.toFixed(1) + 'px,' + y.toFixed(1) + 'px)';
      m.row.style.zIndex = y !== 0 ? '2' : '0';
      const half = lite ? p >= 0.5 : null;
      m.posCell.textContent = lite ? (half ? r.pos : r.bpos) : tick(r.bpos, r.pos, e);
      m.pCell.textContent = tick(r.bp, r.p, e);
      m.gdCell.textContent = signed(tick(r.bgd, r.gdn, e));
      m.ptsCell.textContent = tick(r.bpts, r.pts, e);
      // the arrow fades in once the row is under way
      m.m.style.opacity = clamp((p - 0.35) / 0.4, 0, 1).toFixed(3);
    });
  }

  window.FT = {
    skin() { return SK; },
    plan: planSound,
    headerPlan,
    soundStep,
    palette() { return PAL; },
    build(cfg) {
      const stage = document.getElementById('stage');
      stage.textContent = '';
      // the Sky look's header: the competition's logo in white where the app made it so (its own shape decides the name)
      if (cfg.sky && cfg.compLogoWhite) cfg = Object.assign({}, cfg, { compLogo: cfg.compLogoWhite, compLogoAspect: cfg.compLogoWhiteAspect });
      let h = hexOk(cfg.home && cfg.home.color, '#C8102E'), a = hexOk(cfg.away && cfg.away.color, '#1B3F8F');
      // two clubs in near the same colour: the away side in its second colour (or white) so both are told apart
      if (dist(h, a) < 120) a = hexOk(cfg.away && cfg.away.color2, lum(h) > 0.4 ? '#1B3F8F' : '#F2F2F2');
      const colours = { h, a };
      applySkin(stage, cfg, colours);
      planSound(cfg);
      segs = [];
      // at the family's pop-up place when the app gives it (cfg.box), else the lower third's left as always
      let into = stage;
      const bx = cfg.box;
      if (bx && isFinite(bx.x) && isFinite(bx.y) && isFinite(bx.s) && bx.s > 0) {
        into = el('div', 'box');
        into.style.left = (+bx.x).toFixed(1) + 'px';
        into.style.top = (+bx.y).toFixed(1) + 'px';
        into.style.transform = 'scale(' + (+bx.s).toFixed(3) + ')';
        stage.appendChild(into);
      }
      (cfg.seq || []).forEach((s) => {
        const o = s.kind === 'table' ? table(cfg, colours) : stats(cfg, colours);
        if (into !== stage) { o.el.style.left = '0'; o.el.style.bottom = '0'; }
        into.appendChild(o.el);
        segs.push(Object.assign({ at: s.at, show: s.show, out: s.out }, o));
      });
      len = cfg.length || (segs.length ? segs[segs.length - 1].at + segs[segs.length - 1].show + segs[segs.length - 1].out : 0);
      return len;
    },
    // everything at ms into the run: each lower third rises from the bottom (its parts following one after another),
    // stays, then slides down
    draw(ms) {
      if (typeof BX !== 'undefined') soundStep(ms).forEach((n) => BX.sound(n, 0.7, 0));
      segs.forEach((s, idx) => {
        const t = ms - s.at;
        const e = s.el;
        // the box stays where it is from the table to the stats (only its content changes): it rises with the first part
        // and goes with the last
        const last = idx === segs.length - 1;
        const end = last ? s.show + s.out : segs[idx + 1].at - s.at;
        if (t < 0 || t > end) { e.style.visibility = 'hidden'; return; }
        e.style.visibility = 'visible';
        const h = e.offsetHeight + 80;
        // how far on it is, 0 off to 1 all there, and how it arrives and goes by skin (SK.enter)
        const on = idx === 0 && t < IN ? easeOut(t / IN) : last && t > s.show ? 1 - easeIn(clamp((t - s.show) / s.out, 0, 1)) : 1;
        const mode = SK.enter;
        e.style.opacity = '1';
        e.style.clipPath = 'none';
        if (mode === 'fade') {
          e.style.opacity = on.toFixed(3);
          e.style.transform = 'translateY(' + ((1 - on) * 28).toFixed(1) + 'px)';
        } else if (mode === 'wipe') {
          e.style.clipPath = 'inset(0 ' + ((1 - on) * 100).toFixed(2) + '% 0 0)';
          e.style.transform = 'none';
        } else if (mode === 'pop') {
          e.style.opacity = on.toFixed(3);
          e.style.transformOrigin = '50% 100%';
          e.style.transform = 'translateY(' + ((1 - on) * 40).toFixed(1) + 'px) scale(' + (0.92 + 0.08 * on).toFixed(3) + ')';
        } else {
          e.style.transform = 'translateY(' + ((1 - on) * h).toFixed(1) + 'px)';
        }
        // the rows follow the header, one after another
        s.items.forEach((it, i) => {
          const p = clamp((t - 350 - i * 70) / 280, 0, 1);
          it.style.opacity = p.toFixed(3);
          it._x = (1 - easeOut(p)) * -28;
          it.style.transform = 'translateX(' + it._x.toFixed(1) + 'px)';
        });
        if (s.moves) animateMoves(s, t);
        // the bars grow from an even split to their share once their row is in
        if (s.bars) {
          s.bars.forEach((b) => {
            const p = easeOut(clamp((t - 700 - b.i * 70) / 650, 0, 1));
            const f = 0.5 + (b.share - 0.5) * p;
            b.bh.style.width = 'calc(' + (f * 100).toFixed(2) + '% - 1.5px)';
            b.ba.style.width = 'calc(' + ((1 - f) * 100).toFixed(2) + '% - 1.5px)';
          });
        }
      });
    },
  };
})();
