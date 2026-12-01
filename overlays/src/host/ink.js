// The colour of text on a ground that is not ours to choose (a club's kit, a competition's colour): white on dark, near-black
// on light by WCAG contrast (at least 4.5:1 against every ground the text can stand on); on a mid-tone, where neither reaches
// it, the ground stays as it is and a soft shade goes behind the text. The same sums as TextInk.java (InkTest checks them
// against each other). window.INK in the pages, module.exports under Node.
(function (root) {
  const MIN = 4.5;
  const WHITE = '#FFFFFF', NEAR_BLACK = '#0B1020';
  const SHADE = [0.30, 0.45, 0.60, 0.75, 0.90];
  const rgb = (h) => [1, 3, 5].map((i) => parseInt(h.substr(i, 2), 16));
  const hex = (c) => '#' + c.map((v) => ('0' + v.toString(16)).slice(-2)).join('').toUpperCase();
  const chan = (v) => { const s = v / 255; return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4); };
  const lum = (h) => { const c = rgb(h); return 0.2126 * chan(c[0]) + 0.7152 * chan(c[1]) + 0.0722 * chan(c[2]); };
  const contrast = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
  const mix = (a, b, t) => { const x = rgb(a), y = rgb(b); return hex(x.map((v, i) => Math.round(v + (y[i] - v) * t))); };
  const worst = (ink, grounds) => grounds.reduce((w, g) => Math.min(w, contrast(ink, g)), 21);

  // {ink, scrim: null | {colour, alpha}, ratio}: the ink for text on any of the grounds ('#RRGGBB'), and the shade behind it
  function pick(grounds) {
    const gs = Array.isArray(grounds) ? grounds : [grounds];
    const cw = worst(WHITE, gs), cb = worst(NEAR_BLACK, gs);
    if (Math.max(cw, cb) >= MIN) return cw >= cb ? { ink: WHITE, scrim: null, ratio: cw } : { ink: NEAR_BLACK, scrim: null, ratio: cb };
    let best = null, bestA = 9;
    [[WHITE, '#000000', cw], [NEAR_BLACK, '#FFFFFF', cb]].forEach((k) => {
      for (const a of SHADE) {
        const aq = Math.round(a * 255) / 255;
        const r = worst(k[0], gs.map((g) => mix(g, k[1], aq)));
        if (r >= MIN) {
          if (a < bestA - 1e-6 || (Math.abs(a - bestA) < 1e-6 && best && k[2] > best.base)) { bestA = a; best = { ink: k[0], scrim: { colour: k[1], alpha: aq }, ratio: r, base: k[2] }; }
          break;
        }
      }
    });
    return best || { ink: WHITE, scrim: { colour: '#000000', alpha: 0.9 }, ratio: 21 };
  }

  // ink kept if it reads on the ground at min, else moved toward white or black (whichever reads better) until it does
  function legible(ink, ground, min) {
    if (contrast(ink, ground) >= min) return ink;
    const toward = contrast(WHITE, ground) >= contrast('#000000', ground) ? WHITE : '#000000';
    for (let k = 1; k <= 20; k++) { const c = mix(ink, toward, k / 20); if (contrast(c, ground) >= min) return c; }
    return toward;
  }

  // Every text colour a full-time skin needs, each chosen against the ground it stands on (sk: FullTimeSkin's tokens; ha, hb:
  // the clubs' colours for a split header): ink on the page's ground, on a row, on the header (both halves), on the tab; the
  // quieter inks and the arrows legible; and the shade a mid-tone asks for. A look's own preferred ink (the LED's amber) is
  // kept where it reads.
  function palette(sk, ha, hb) {
    const choose = (gs) => {
      const p = pick(gs);
      return sk.prefer && worst(sk.prefer, gs) >= MIN ? { ink: sk.prefer, scrim: null } : p;
    };
    const dimOf = (ink, gs) => {
      let c = mix(ink, gs[0], 0.3);
      for (let i = 0; i < 2; i++) gs.forEach((g) => { c = legible(c, g, MIN); });
      // two grounds no one grey reads on (a white half and a black one): the ink itself, with the header's shade
      return worst(c, gs) >= MIN ? c : ink;
    };
    // the rows and the header stand on the box's gradient (top to foot), not on blocks of their own
    const gradient = sk.panelTop && sk.panelFoot ? [sk.panelTop, sk.panelFoot] : null;
    const rowG = gradient || [sk.row], groundG = [sk.panelFoot || sk.ground];
    const headG = sk.split ? [ha, hb] : [sk.panelTop || sk.head];
    const g = choose(groundG), r = choose(rowG), h = choose(headG), t = choose([sk.tab]);
    return {
      ink: g.ink, inkRow: r.ink, inkHead: h.ink, tabInk: t.ink,
      dim: dimOf(g.ink, groundG), dimRow: dimOf(r.ink, rowG), dimHead: dimOf(h.ink, headG),
      up: rowG.reduce((c, gr) => legible(c, gr, MIN), '#3DDC84'), dn: rowG.reduce((c, gr) => legible(c, gr, MIN), '#FF6B6B'),
      scrim: { ground: g.scrim, row: r.scrim, head: h.scrim, tab: t.scrim },
      on: { ground: groundG, row: rowG, head: headG, tab: [sk.tab] },
    };
  }

  // the shade as a CSS colour
  const css = (s) => { const c = rgb(s.colour); return 'rgba(' + c.join(',') + ',' + s.alpha.toFixed(3) + ')'; };

  const api = { MIN, WHITE, NEAR_BLACK, SHADE, lum, contrast, mix, pick, css, worst, legible, palette };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.INK = api;
})(typeof window !== 'undefined' ? window : this);
