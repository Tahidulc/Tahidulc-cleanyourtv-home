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

  // the shade as a CSS colour
  const css = (s) => { const c = rgb(s.colour); return 'rgba(' + c.join(',') + ',' + s.alpha.toFixed(3) + ')'; };

  const api = { MIN, WHITE, NEAR_BLACK, SHADE, lum, contrast, mix, pick, css };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.INK = api;
})(typeof window !== 'undefined' ? window : this);
