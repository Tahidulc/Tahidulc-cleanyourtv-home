// The pop-up looks (looks.js), live: BROADCAST.start({look (PopLooks.LOOKS: angled glossy silver blocks clean neon minimal
// chrome panels pills gold purple stars pattern mint), kind ('kickoff', 'restart': after a goal, 'second', 'full'), home,
// away ({name, short, crest, color, color2}), compName, score, prev (the score before a goal, to tick from), side (1 home,
// 2 away: the side that scored; 0 not known, no tick), scorer, goalMin, goalMark ('og', 'pen'), assist, light (lighter
// motion), handback (held at the close, for the app to move the bar into its board: BX.handback), sound (false: none),
// volume, q, hold}) plays it once over a see-through page, then calls done(). With hold it gets everything ready, calls
// prepared() and waits for BROADCAST.go(). Its sound, as it comes in, is the classic pop-up's for its moment
// (PopLooks.SOUNDS; another can be dropped in here, in SOUND).
(function () {
  const stage = document.getElementById('stage');
  // the 1920 x 1080 stage, as large as fits, in the middle (as strap-host.js fits its own), looked at every frame
  function fit() {
    const de = document.documentElement;
    const vw = de.clientWidth || window.innerWidth || 1920, vh = de.clientHeight || window.innerHeight || 1080;
    if (stage._fitW === vw && stage._fitH === vh) return;
    stage._fitW = vw; stage._fitH = vh;
    const k = Math.min(vw / 1920, vh / 1080);
    stage.style.transform = 'translate(' + (vw - 1920 * k) / 2 + 'px,' + (vh - 1080 * k) / 2 + 'px) scale(' + k + ')';
  }
  fit();
  window.addEventListener('resize', fit);
  // each moment's sound (sfx/), as it comes in: for now the classic pop-up's (kickoff-host.js)
  const SOUND = { kickoff: 'popup-kickoff', restart: 'popup-second', second: 'popup-second', full: 'popup-second' };
  let cfg = null, raf = 0, finished = false, began = false, going = false, readyNow = false;
  window.BROADCAST = {
    start(c) {
      if (cfg) return;
      cfg = typeof c === 'string' ? JSON.parse(c) : c;
      const side = (t) => ({ name: (t && t.name) || '', short: (t && t.short) || '', crest: (t && t.crest) || '', color: t && t.color, color2: t && t.color2 });
      const goal = cfg.kind === 'restart';
      window.LOOK_CFG = {
        look: String(cfg.look || '').toLowerCase().replace(/[^a-z]/g, ''), kind: cfg.kind, home: side(cfg.home), away: side(cfg.away),
        compName: cfg.compName || '', score: cfg.score || [0, 0], prev: cfg.prev || null, side: goal ? +cfg.side || 0 : 0,
        scorer: goal ? String(cfg.scorer || '') : '', goalMin: goal ? String(cfg.goalMin || '') : '',
        goalMark: goal && /^(og|pen)$/.test(cfg.goalMark || '') ? cfg.goalMark : '', assist: goal ? String(cfg.assist || '') : '',
        light: !!cfg.light,
      };
      window.onBroadcastReady = () => {
        quality(cfg.q && Object.keys(cfg.q).length ? cfg.q : auto());
        readyNow = true;
        if (cfg.hold && !going) BX.prepared(); else play();
      };
      window.onBroadcastFailed = (e) => { BX.log('could not start: ' + e); finish(); };
      BX.load('looks.js').catch((e) => { BX.log(e); finish(); });
    },
    go() {
      going = true;
      if (readyNow) play();
    },
    stop: () => finish(),
  };
  // How much this TV can draw (BX.bench2d, the strap's yardstick): on a TV as slow as the TCL, no blurs or shadows.
  function auto() {
    const ms = BX.bench2d();
    BX.log('fill ' + ms.toFixed(1) + ' ms here');
    return ms < 16 ? {} : { flat: true };
  }
  function quality(q) {
    if (q.flat) document.documentElement.classList.add('flat');
    BX.log('quality ' + JSON.stringify(q) + ', look ' + window.LOOK.look + ', ' + window.LOOK.kind);
  }
  // off when the app says (cfg.sound false), at the app's level otherwise (a goal's 0.25 on the TV)
  function sound() {
    const s = SOUND[cfg.kind] || SOUND.kickoff;
    if (cfg.sound !== false) BX.sound(s, cfg.volume == null ? 1 : cfg.volume, 0);
  }
  function play() {
    if (finished || began) return;
    began = true;
    const L = window.LOOK, times = L.times;
    sound();
    const t0 = performance.now();
    let first = true;
    const frame = (now) => {
      if (finished) return;
      const t = (now - t0) / 1000;
      fit();
      const d0 = performance.now();
      // the app takes the bar from here into its board's place (it asked: cfg.handback): held on the close's first frame
      if (cfg.handback && t >= times.out) {
        L.draw(times.out);
        if (first) { first = false; BX.started(); }
        const r = L.rect();
        BX.handback(r.x, r.y, r.w, r.h);
        return;
      }
      L.draw(t);
      BX.meter(performance.now() - d0, now);
      if (first) { first = false; BX.started(); BX.log(BX.view()); }
      if (t >= times.end) { finish(); return; }
      raf = requestAnimationFrame(frame);
    };
    raf = requestAnimationFrame(frame);
  }
  function finish() {
    if (finished) return;
    finished = true;
    cancelAnimationFrame(raf);
    BX.log(BX.meterWords());
    stage.style.visibility = 'hidden';
    BX.done();
  }
  BX.ready();
})();
