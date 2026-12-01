// The full-time lower thirds, live: BROADCAST.start({kind: 'fulltime', home, away ({name, short, crest, color, color2}),
// compName, compLogo, score, table (rows), stats (rows), seq ([{kind: 'table'|'stats', at, show, out}] in ms), length, q,
// freeze}) plays them once over a see-through page, then calls done(). With freeze (a time in ms) it draws that one moment
// and stays, for the previews. The stage is the 1920 x 1080 picture fitted to the screen every frame. No sound.
(function () {
  const stage = document.getElementById('stage');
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
  let cfg = null, raf = 0, finished = false, began = false, going = false, readyNow = false, len = 0;
  window.BROADCAST = {
    start(c) {
      if (cfg) return;
      cfg = typeof c === 'string' ? JSON.parse(c) : c;
      try {
        len = window.FT.build(cfg);
      } catch (e) {
        BX.log('could not start: ' + e);
        finish();
        return;
      }
      if (cfg.q && cfg.q.flat) document.documentElement.classList.add('flat');
      readyNow = true;
      if (cfg.freeze != null) { fit(); window.FT.draw(+cfg.freeze); return; }
      if (cfg.hold && !going) BX.prepared(); else play();
    },
    go() {
      going = true;
      if (readyNow) play();
    },
    stop: () => finish(),
  };
  function play() {
    if (finished || began) return;
    began = true;
    const t0 = performance.now();
    let first = true;
    const frame = (now) => {
      if (finished) return;
      const t = now - t0;
      fit();
      window.FT.draw(Math.max(0, t));
      if (first) { first = false; BX.started(); BX.log(BX.view()); }
      if (t >= len) { finish(); return; }
      raf = requestAnimationFrame(frame);
    };
    raf = requestAnimationFrame(frame);
  }
  function finish() {
    if (finished) return;
    finished = true;
    cancelAnimationFrame(raf);
    stage.style.visibility = 'hidden';
    BX.done();
  }
  BX.ready();
})();
