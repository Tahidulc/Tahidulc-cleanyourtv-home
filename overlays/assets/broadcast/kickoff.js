'use strict';
/*
 * Pre-match line-ups mock-up: a procedural stadium (lit for the ground's place, date and kick-off time) with the
 * Whitebrook Road Sports line-up sequence over it. Deterministic: drawFrame(t) draws second t of the sequence.
 * window.PLAN (one entry of plans.json) and window.DATA (assets/data.json) are injected before load.
 */
(function () {
  const W = 1920, H = 1080;
  const cvs = document.getElementById('c');
  const ctx = cvs.getContext('2d');
  const PLAN = window.PLAN, DATA = window.DATA;
  const COND = PLAN.cond;
  const IS_NIGHT = COND === 'night', IS_SUNSET = COND === 'sunset';

  // ================================================================ helpers
  const PI = Math.PI, TAU = 2 * PI, DEG = PI / 180;
  const clamp = (x, a = 0, b = 1) => (x < a ? a : x > b ? b : x);
  const lerp = (a, b, k) => a + (b - a) * k;
  const smooth = (k) => k * k * (3 - 2 * k);
  const ramp = (a, b, x) => clamp((x - a) / (b - a));
  const sstep = (a, b, x) => smooth(ramp(a, b, x));
  const eOut3 = (k) => 1 - Math.pow(1 - k, 3);
  const eIn3 = (k) => k * k * k;
  const eInOut3 = (k) => (k < 0.5 ? 4 * k * k * k : 1 - Math.pow(-2 * k + 2, 3) / 2);
  const eOutExpo = (k) => (k >= 1 ? 1 : 1 - Math.pow(2, -10 * k));
  const eOutBack = (k, s = 1.70158) => 1 + (s + 1) * Math.pow(k - 1, 3) + s * Math.pow(k - 1, 2);
  function mulberry(seed) {
    let a = seed >>> 0;
    return function () {
      a = (a + 0x6d2b79f5) >>> 0;
      let t = a;
      t = Math.imul(t ^ (t >>> 15), t | 1);
      t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }
  function hash(a, b) {
    let h = (Math.imul(a | 0, 374761393) + Math.imul(b | 0, 668265263)) | 0;
    h = Math.imul(h ^ (h >>> 13), 1274126177);
    return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
  }
  function mk(w, h) { const c = document.createElement('canvas'); c.width = w; c.height = h; return c; }
  const hex = (h) => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16)];
  const rgba = (c, a) => `rgba(${c[0] | 0},${c[1] | 0},${c[2] | 0},${a})`;

  // value noise + fbm
  const PERM = new Uint8Array(512), GRD = new Float32Array(256);
  (function () {
    const R = mulberry(1234);
    for (let i = 0; i < 256; i++) { PERM[i] = i; GRD[i] = R(); }
    for (let i = 255; i > 0; i--) { const j = (R() * (i + 1)) | 0; const tt = PERM[i]; PERM[i] = PERM[j]; PERM[j] = tt; }
    for (let i = 0; i < 256; i++) PERM[i + 256] = PERM[i];
  })();
  function vnoise(x, y) {
    const xi = Math.floor(x), yi = Math.floor(y), xf = x - xi, yf = y - yi;
    const X = xi & 255, Y = yi & 255;
    const a = GRD[PERM[PERM[X] + Y]], b = GRD[PERM[PERM[X + 1] + Y]], c = GRD[PERM[PERM[X] + Y + 1]], d = GRD[PERM[PERM[X + 1] + Y + 1]];
    const u = xf * xf * (3 - 2 * xf), v = yf * yf * (3 - 2 * yf);
    return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
  }
  function fbm(x, y, oct) {
    let s = 0, a = 0.5, f = 1, n = 0;
    for (let i = 0; i < oct; i++) { s += a * vnoise(x * f + i * 17.31, y * f - i * 9.13); n += a; f *= 2.03; a *= 0.5; }
    return s / n;
  }

  // ================================================================ brand + teams
  const VIOLET = '#6D28F2', CORAL = '#FF6B6B', LILAC = '#C2ADFF', PEACH = '#FFA196', NIGHT = '#07090F';
  // The live overlays pass each side's colours (DATA.home.color, color2, short): the mock-up's own two clubs otherwise.
  const TEAMS = (function () {
    const T = {
    home: { c1: '#EF0107', c2: '#7A0004', ink: '#FFFFFF', short: 'ARS', kit: { shirt: [222, 12, 20], sleeve: [244, 244, 244], shorts: [244, 244, 244], socks: [222, 12, 20] }, gk: { shirt: [40, 190, 160], sleeve: [40, 190, 160], shorts: [30, 120, 104], socks: [40, 190, 160] } },
    away: { c1: '#F5A623', c2: '#8F5600', ink: '#121212', short: 'HUL', kit: { shirt: [246, 160, 30], sleeve: [246, 160, 30], shorts: [18, 18, 20], socks: [246, 160, 30] }, gk: { shirt: [60, 98, 228], sleeve: [60, 98, 228], shorts: [36, 60, 150], socks: [60, 98, 228] } },
    };
    const rgb = (h) => { const m = /^#?([0-9a-f]{6})$/i.exec(h || ''); if (!m) return null; const v = parseInt(m[1], 16); return [(v >> 16) & 255, (v >> 8) & 255, v & 255]; };
    const hex = (c) => '#' + c.map((v) => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, '0')).join('');
    for (const side of ['home', 'away']) {
      const d = DATA && DATA[side], c = d && rgb(d.color);
      if (!c) continue;
      const c2 = rgb(d.color2) || [244, 244, 244];
      const light = (0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]) / 255 > 0.6;
      T[side] = { c1: hex(c), c2: hex(c.map((v) => v * 0.5)), ink: light ? '#121212' : '#FFFFFF', short: (d.short || d.name || side).slice(0, 3).toUpperCase(),
        kit: { shirt: c, sleeve: c, shorts: c2, socks: c }, gk: T[side].gk };
    }
    return T;
  })();
  const REF_KIT = { shirt: [22, 24, 30], sleeve: [22, 24, 30], shorts: [18, 18, 22], socks: [22, 24, 30] };

  // ================================================================ sun for the ground, the date and the time
  function solar(ms, lat, lon) {
    const n = ms / 86400000 + 2440587.5 - 2451545.0;
    const L = (((280.46 + 0.9856474 * n) % 360) + 360) % 360;
    const g = ((((357.528 + 0.9856003 * n) % 360) + 360) % 360) * DEG;
    const lam = (L + 1.915 * Math.sin(g) + 0.02 * Math.sin(2 * g)) * DEG;
    const eps = (23.439 - 0.0000004 * n) * DEG;
    const ra = Math.atan2(Math.cos(eps) * Math.sin(lam), Math.cos(lam));
    const dec = Math.asin(Math.sin(eps) * Math.sin(lam));
    const gmst = (((18.697374558 + 24.06570982441908 * n) % 24) + 24) % 24;
    const ha = (gmst * 15 + lon) * DEG - ra;
    const la = lat * DEG;
    const alt = Math.asin(Math.sin(la) * Math.sin(dec) + Math.cos(la) * Math.cos(dec) * Math.cos(ha));
    const az = Math.atan2(-Math.sin(ha), Math.tan(dec) * Math.cos(la) - Math.sin(la) * Math.cos(ha));
    return { alt: alt / DEG, az: (((az / DEG) % 360) + 360) % 360 };
  }
  const KO = PLAN.ko.split(':').map(Number);
  // the walk-out, about three minutes before kick-off (November: UK time is UTC)
  const SCENE_MS = PLAN.at ? PLAN.at - 180000 : Date.UTC(2026, 10, 7, KO[0], KO[1] - 3, 0);   // live: the game's own kick-off
  const SOL = solar(SCENE_MS, DATA.lat, DATA.lon);
  const BEARING = -6; // compass bearing of the procedural ground's long axis (+x)
  const SPHI = (SOL.az - BEARING) * DEG;
  const SALT = SOL.alt * DEG;
  const SUN = [Math.cos(SPHI) * Math.cos(SALT), Math.sin(SALT), Math.sin(SPHI) * Math.cos(SALT)];
  const SUN_ON = !IS_NIGHT && SOL.alt > -0.4;

  // ================================================================ the look for the condition
  const CFG = {
    day: {
      sun: [2.75, 2.4, 1.9], sky: [0.44, 0.51, 0.66], bounce: [0.1, 0.12, 0.08], flood: 0.0, floodCol: [1, 1, 1],
      haze: [0.6, 0.68, 0.82], hazeK: 1 / 2600, expo: 1.8, pods: 0, rain: 0, grade: 'day', bloom: 0.22, standFlood: 1, pitchFlood: 1, camFlip: 0,
    },
    sunset: {
      sun: [2.6, 1.15, 0.48], sky: [0.2, 0.18, 0.26], bounce: [0.05, 0.045, 0.05], flood: 1.0, floodCol: [1.0, 0.97, 0.94],
      haze: [0.36, 0.28, 0.32], hazeK: 1 / 1700, expo: 1.7, pods: 0.85, rain: 0, grade: 'sunset', bloom: 0.45, standFlood: 0.45, pitchFlood: 0.55, camFlip: 1,
    },
    night: {
      sun: [0, 0, 0], sky: [0.022, 0.026, 0.04], bounce: [0.02, 0.02, 0.022], flood: 1.15, floodCol: [0.95, 0.99, 1.05],
      haze: [0.05, 0.055, 0.068], hazeK: 1 / 700, expo: 1.35, pods: 1.0, rain: 1, grade: 'night', bloom: 0.55, standFlood: 0.3, pitchFlood: 0.66, camFlip: 0,
    },
  }[COND];
  const TONE = new Uint8Array(4096);
  for (let i = 0; i < 4096; i++) { const v = (i / 4095) * 8; TONE[i] = Math.round(255 * Math.pow(1 - Math.exp(-v * CFG.expo), 1 / 2.2)); }
  const tn = (v) => TONE[v <= 0 ? 0 : v >= 8 ? 4095 : (v * 511.875) | 0];
  const toLin = (c) => [Math.pow(c[0] / 255, 2.2), Math.pow(c[1] / 255, 2.2), Math.pow(c[2] / 255, 2.2)];
  const strLin = (c) => `rgb(${tn(c[0])},${tn(c[1])},${tn(c[2])})`;
  const HAZE_D = [tn(CFG.haze[0]), tn(CFG.haze[1]), tn(CFG.haze[2])];

  // ================================================================ the ground: bowl, stands, roof
  const A0 = 60, B0 = 41, RC = 16; // inner edge of the bowl: a rounded rectangle
  const PL = 52.5, PW = 34; // the pitch
  function sdRR(x, z) {
    const qx = Math.abs(x) - (A0 - RC), qz = Math.abs(z) - (B0 - RC);
    const mx = qx > 0 ? qx : 0, mz = qz > 0 ? qz : 0;
    return Math.sqrt(mx * mx + mz * mz) + Math.min(Math.max(qx, qz), 0) - RC;
  }
  const RING = [];
  (function () {
    const sx = A0 - RC, sz = B0 - RC;
    const seg = (ax, az, bx, bz, nx, nz, n) => { for (let k = 0; k < n; k++) { const u = k / n; RING.push({ x: ax + (bx - ax) * u, z: az + (bz - az) * u, nx, nz }); } };
    const arc = (cx, cz, a0, n) => { for (let k = 0; k < n; k++) { const a = a0 + (PI / 2) * (k / n); RING.push({ x: cx + RC * Math.cos(a), z: cz + RC * Math.sin(a), nx: Math.cos(a), nz: Math.sin(a) }); } };
    seg(A0, -sz, A0, sz, 1, 0, 16); arc(sx, sz, 0, 10);
    seg(sx, B0, -sx, B0, 0, 1, 28); arc(-sx, sz, PI / 2, 10);
    seg(-A0, sz, -A0, -sz, -1, 0, 16); arc(-sx, -sz, PI, 10);
    seg(-sx, -B0, sx, -B0, 0, -1, 28); arc(sx, -sz, 1.5 * PI, 10);
    let s = 0;
    for (let i = 0; i < RING.length; i++) { RING[i].s = s; const q = RING[(i + 1) % RING.length]; s += Math.hypot(q.x - RING[i].x, q.z - RING[i].z); }
  })();
  const NR = RING.length;
  // the stand, outward from the inner edge (d) and up (y); each point names the stretch that ends there
  const ROOF = { dIn: 7, dOut: 49, yIn: 34.6, yOut: 37.4, th: 1.6 };
  const roofY = (d) => lerp(ROOF.yIn, ROOF.yOut, (d - ROOF.dIn) / (ROOF.dOut - ROOF.dIn));
  const PROF = [
    { d: 0, y: 0 },
    { d: 0, y: 1.3, m: 'wall' },
    { d: 1.6, y: 1.3, m: 'walk' },
    { d: 6.4, y: 3.6, m: 'seatL' },
    { d: 11.2, y: 5.9, m: 'seatL' },
    { d: 16.0, y: 8.2, m: 'seatL' },
    { d: 20.8, y: 10.5, m: 'seatL' },
    { d: 20.8, y: 13.4, m: 'fascia' },
    { d: 23.0, y: 13.4, m: 'walk' },
    { d: 27.6, y: 16.8, m: 'seatU' },
    { d: 32.2, y: 20.2, m: 'seatU' },
    { d: 36.8, y: 23.6, m: 'seatU' },
    { d: 41.4, y: 27.0, m: 'seatU' },
    { d: 46.0, y: 30.4, m: 'seatU' },
    { d: 46.0, y: roofY(46), m: 'back' },
  ];
  const STAND_T = new Float32Array(186);
  for (let i = 0; i < 186; i++) {
    const d = i * 0.25;
    let y = 0;
    for (let j = 1; j < PROF.length; j++) {
      const a = PROF[j - 1], b = PROF[j];
      if (d >= a.d && d <= b.d) { const yy = b.d === a.d ? Math.max(a.y, b.y) : lerp(a.y, b.y, (d - a.d) / (b.d - a.d)); if (yy > y) y = yy; }
    }
    STAND_T[i] = y;
  }

  // sunlight reaching a point (soft-edged), marching toward the sun over the bowl's stands and roof
  const LHX = Math.cos(SPHI), LHZ = Math.sin(SPHI), TANALT = Math.tan(Math.max(SALT, 0.0015));
  function sunVis(px, py, pz) {
    if (!SUN_ON) return 0;
    let minC = 1e9;
    for (let s = 0.9; s < 480; s += 1.25) {
      const h = py + TANALT * s;
      if (h > 41.2) break;
      const qx = px + LHX * s, qz = pz + LHZ * s;
      const d = sdRR(qx, qz);
      if (d > 49.6) break;
      if (d >= 0) {
        if (d < 46) { const c = h - STAND_T[(d * 4) | 0]; if (c < minC) minC = c; }
        else if (h < roofY(46)) return 0;
        if (d >= ROOF.dIn) { const yb = roofY(d); if (h > yb - 0.25 && h < yb + ROOF.th + 0.25) return 0; }
      }
    }
    return sstep(-0.45, 0.45, minC);
  }

  // ================================================================ materials and faces
  const MAT = {
    wall: { c: [30, 32, 38], flood: 0.3 },
    walk: { c: [96, 98, 102], flood: 0.3 },
    seatL: { c: [84, 20, 27], flood: 0.34, crowd: 1 },
    seatU: { c: [84, 20, 27], flood: 0.24, crowd: 1 },
    fascia: { c: [24, 26, 32], flood: 0.25 },
    back: { c: [40, 42, 48], flood: 0.12 },
    roofTop: { c: [206, 210, 216], flood: 0.0 },
    roofBot: { c: [128, 132, 140], flood: 0.2 },
    roofIn: { c: [46, 49, 56], flood: 0.06 },
    board: { c: [20, 20, 24], flood: 0.3 },
  };
  for (const k in MAT) MAT[k].lin = toLin(MAT[k].c);
  function skyOcc(mat, d) {
    if (mat === 'roofTop') return 1;
    if (mat === 'board') return 0.85;
    if (mat === 'roofBot') return 0.42;
    if (d < ROOF.dIn) return 0.8;
    return clamp(0.78 - (0.55 * (d - ROOF.dIn)) / (ROOF.dOut - ROOF.dIn), 0.2, 1);
  }
  function lightVec(nx, ny, nz, occ, floodK, vis) {
    const skyK = (0.55 + 0.45 * ny) * occ, bK = 0.5 - 0.5 * ny;
    const nl = Math.max(0, nx * SUN[0] + ny * SUN[1] + nz * SUN[2]) * vis;
    const fl = CFG.flood * floodK * (floodK > 1 ? CFG.pitchFlood : CFG.standFlood);
    return [
      CFG.sky[0] * skyK + CFG.bounce[0] * bK + CFG.sun[0] * nl + fl * CFG.floodCol[0],
      CFG.sky[1] * skyK + CFG.bounce[1] * bK + CFG.sun[1] * nl + fl * CFG.floodCol[1],
      CFG.sky[2] * skyK + CFG.bounce[2] * bK + CFG.sun[2] * nl + fl * CFG.floodCol[2],
    ];
  }

  const FACES = [];
  const vtx = (i, d, y) => { const p = RING[((i % NR) + NR) % NR]; return [p.x + p.nx * d, y, p.z + p.nz * d]; };
  function addQuad(v, mat, ex, extra) {
    const ax = v[1][0] - v[0][0], ay = v[1][1] - v[0][1], az = v[1][2] - v[0][2];
    const bx = v[3][0] - v[0][0], by = v[3][1] - v[0][1], bz = v[3][2] - v[0][2];
    let nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
    const nl = Math.hypot(nx, ny, nz);
    if (nl < 1e-9) return null;
    nx /= nl; ny /= nl; nz /= nl;
    if (nx * ex[0] + ny * ex[1] + nz * ex[2] < 0) { nx = -nx; ny = -ny; nz = -nz; }
    const c = [(v[0][0] + v[1][0] + v[2][0] + v[3][0]) / 4, (v[0][1] + v[1][1] + v[2][1] + v[3][1]) / 4, (v[0][2] + v[1][2] + v[2][2] + v[3][2]) / 4];
    const f = Object.assign({ v, n: [nx, ny, nz], c, mat }, extra);
    FACES.push(f);
    return f;
  }
  for (let i = 0; i < NR; i++) {
    const p = RING[i], q = RING[(i + 1) % NR];
    let onx = p.nx + q.nx, onz = p.nz + q.nz; const ol = Math.hypot(onx, onz); onx /= ol; onz /= ol;
    for (let j = 1; j < PROF.length; j++) {
      const a = PROF[j - 1], b = PROF[j], m = b.m;
      const v = [vtx(i, a.d, a.y), vtx(i + 1, a.d, a.y), vtx(i + 1, b.d, b.y), vtx(i, b.d, b.y)];
      const ex = m === 'wall' || m === 'fascia' || m === 'back' ? [-onx, 0, -onz] : m === 'walk' ? [0, 1, 0] : [-onx, 1, -onz];
      addQuad(v, m, ex, { ring: i, dMid: (a.d + b.d) / 2, onx, onz, band: j, s: p.s });
    }
    const bands = [ROOF.dIn, ROOF.dIn + 12, ROOF.dIn + 26, ROOF.dOut];
    for (let k = 0; k < 3; k++) {
      const d0 = bands[k], d1 = bands[k + 1];
      addQuad([vtx(i, d0, roofY(d0) + ROOF.th), vtx(i + 1, d0, roofY(d0) + ROOF.th), vtx(i + 1, d1, roofY(d1) + ROOF.th), vtx(i, d1, roofY(d1) + ROOF.th)], 'roofTop', [0, 1, 0], { ring: i, dMid: (d0 + d1) / 2, onx, onz, band: k, s: p.s });
      addQuad([vtx(i, d0, roofY(d0)), vtx(i + 1, d0, roofY(d0)), vtx(i + 1, d1, roofY(d1)), vtx(i, d1, roofY(d1))], 'roofBot', [0, -1, 0], { ring: i, dMid: (d0 + d1) / 2, onx, onz, band: k, s: p.s });
    }
    const r0 = ROOF.dIn;
    addQuad([vtx(i, r0, roofY(r0)), vtx(i + 1, r0, roofY(r0)), vtx(i + 1, r0, roofY(r0) + ROOF.th), vtx(i, r0, roofY(r0) + ROOF.th)], 'roofIn', [-onx, 0, -onz], { ring: i, dMid: r0, onx, onz, s: p.s });
  }
  // LED boards round the pitch (two-sided)
  (function () {
    const bx = PL + 4.5, bz = PW + 4.4, hgt = 0.95;
    let s = 0;
    const run = (x0, z0, x1, z1, n, nx, nz) => {
      for (let k = 0; k < n; k++) {
        const a = k / n, b = (k + 1) / n;
        const ax = lerp(x0, x1, a), az = lerp(z0, z1, a), cx = lerp(x0, x1, b), cz = lerp(z0, z1, b);
        addQuad([[ax, 0, az], [cx, 0, cz], [cx, hgt, cz], [ax, hgt, az]], 'board', [nx, 0, nz], { two: 1, s, dMid: -3 });
        s += Math.hypot(cx - ax, cz - az);
      }
    };
    run(-50, bz, 50, bz, 25, 0, -1);
    run(bx, 30, bx, -30, 15, -1, 0);
    run(50, -bz, -50, -bz, 25, 0, 1);
    run(-bx, -30, -bx, 30, 15, 1, 0);
  })();
  // light pods along the roof's inner edge
  const PODS = [];
  for (let i = 0; i < NR; i++) {
    const py = roofY(ROOF.dIn) + 0.45;
    const a = RING[i], b = RING[(i + 1) % NR];
    const px = (a.x + b.x) / 2 + ((a.nx + b.nx) / 2) * (ROOF.dIn - 0.05), pz = (a.z + b.z) / 2 + ((a.nz + b.nz) / 2) * (ROOF.dIn - 0.05);
    const tx = px * 0.25, tz = pz * 0.25;
    let ax = tx - px, ay = -py, az = tz - pz; const al = Math.hypot(ax, ay, az); ax /= al; ay /= al; az /= al;
    PODS.push({ x: px, y: py, z: pz, ax, ay, az });
  }

  // flat lighting per face
  for (const f of FACES) {
    const M = MAT[f.mat];
    let vis = 0;
    const pts = [f.c, f.v[0], f.v[1], f.v[2], f.v[3]];
    for (const p of pts) vis += sunVis(p[0] + f.n[0] * 0.25, p[1] + f.n[1] * 0.25, p[2] + f.n[2] * 0.25);
    vis /= pts.length;
    f.vis = vis;
    f.occ = skyOcc(f.mat, f.dMid);
    const lt = lightVec(f.n[0], f.n[1], f.n[2], f.occ, M.flood, vis);
    let alb = M.lin;
    if (f.mat === 'roofTop') { const rib = (f.ring % 2 === 0 ? 1.0 : 0.94) * (f.band === 0 ? 1.04 : 1); alb = [alb[0] * rib, alb[1] * rib, alb[2] * rib]; }
    if (f.mat === 'roofBot') { const rib = f.ring % 3 === 0 ? 0.8 : 1; alb = [alb[0] * rib, alb[1] * rib, alb[2] * rib]; }
    f.col = [alb[0] * lt[0], alb[1] * lt[1], alb[2] * lt[2]];
    if (f.mat === 'seatL' || f.mat === 'seatU') f.crowd = 1;
  }

  // ================================================================ the crowd, painted once into an atlas
  const TEX = 10; // px per metre in the atlas
  let ATLAS = null;
  const FAN_HOME = { cols: [[24, 24, 30], [36, 36, 44], [50, 48, 56], [20, 24, 40], [70, 70, 78], [96, 90, 84], [196, 20, 30], [214, 26, 36], [160, 16, 26], [232, 232, 232], [58, 40, 30], [30, 48, 70], [110, 112, 118], [150, 140, 128]], w: [12, 12, 9, 9, 7, 3, 6, 3, 3, 5, 4, 6, 5, 3] };
  const FAN_AWAY = { cols: [[245, 164, 34], [228, 146, 22], [20, 20, 22], [34, 34, 40], [50, 48, 56], [242, 172, 52], [14, 14, 14]], w: [12, 8, 9, 6, 4, 6, 5] };
  const SKIN = [[226, 184, 152], [200, 152, 116], [162, 112, 82], [112, 76, 54], [236, 202, 172], [70, 50, 40]];
  const HAIR = [[30, 25, 22], [62, 46, 36], [20, 20, 20], [124, 92, 62], [92, 92, 98]];
  function pick(R, P) { let tot = 0; for (const w of P.w) tot += w; let r = R() * tot; for (let i = 0; i < P.w.length; i++) { r -= P.w[i]; if (r <= 0) return P.cols[i]; } return P.cols[0]; }
  function isAway(f) { return f.mat === 'seatL' && f.ring >= 112 && f.ring <= 127; }
  function buildCrowd() {
    const seat = FACES.filter((f) => f.crowd);
    let x = 0, y = 0, rowH = 0;
    const AW = 4096;
    for (const f of seat) {
      const wid = Math.max(Math.hypot(f.v[1][0] - f.v[0][0], f.v[1][2] - f.v[0][2]), Math.hypot(f.v[2][0] - f.v[3][0], f.v[2][2] - f.v[3][2]));
      const hgt = Math.hypot(f.v[3][0] - f.v[0][0], f.v[3][1] - f.v[0][1], f.v[3][2] - f.v[0][2]);
      const tw = Math.min(110, Math.max(8, Math.ceil(wid * TEX))), th = Math.min(80, Math.max(8, Math.ceil(hgt * TEX)));
      if (x + tw > AW) { x = 0; y += rowH + 2; rowH = 0; }
      f.tile = { x, y, w: tw, h: th, wid, hgt };
      x += tw + 2;
      if (th > rowH) rowH = th;
    }
    ATLAS = mk(AW, y + rowH + 2);
    const a = ATLAS.getContext('2d');
    const R = mulberry(4242);
    for (const f of seat) paintTile(a, f, R);
    const soft = mk(ATLAS.width, ATLAS.height), sg = soft.getContext('2d');
    sg.filter = 'blur(0.45px)'; sg.drawImage(ATLAS, 0, 0); sg.filter = 'none';
    a.clearRect(0, 0, ATLAS.width, ATLAS.height); a.drawImage(soft, 0, 0);
    // the average colour of each tile, for the fill under it
    const img = a.getImageData(0, 0, ATLAS.width, ATLAS.height).data;
    for (const f of seat) {
      const T = f.tile; let r = 0, g = 0, b = 0, n = 0;
      for (let yy = T.y; yy < T.y + T.h; yy += 2) for (let xx = T.x; xx < T.x + T.w; xx += 2) { const o = (yy * ATLAS.width + xx) * 4; r += img[o]; g += img[o + 1]; b += img[o + 2]; n++; }
      f.avg = [r / n, g / n, b / n];
    }
  }
  function paintTile(a, f, R) {
    const T = f.tile, [v0, v1, v2, v3] = f.v;
    const P = (u, v) => [
      lerp(lerp(v0[0], v1[0], u), lerp(v3[0], v2[0], u), v),
      lerp(lerp(v0[1], v1[1], u), lerp(v3[1], v2[1], u), v),
      lerp(lerp(v0[2], v1[2], u), lerp(v3[2], v2[2], u), v),
    ];
    const M = MAT[f.mat];
    const seatLin = M.lin;
    // seats, in blocks so a shadow edge runs through the tile
    const bw = 5, bh = 5;
    for (let by = 0; by < T.h; by += bh) for (let bx = 0; bx < T.w; bx += bw) {
      const u = (bx + bw / 2) / T.w, v = 1 - (by + bh / 2) / T.h;
      const p = P(u, v);
      const vis = sunVis(p[0] + f.n[0] * 0.3, p[1] + f.n[1] * 0.3 + 0.2, p[2] + f.n[2] * 0.3);
      const lt = lightVec(f.n[0], f.n[1], f.n[2], f.occ, M.flood, vis);
      a.fillStyle = strLin([seatLin[0] * lt[0], seatLin[1] * lt[1], seatLin[2] * lt[2]]);
      a.fillRect(T.x + bx, T.y + by, Math.min(bw, T.w - bx), Math.min(bh, T.h - by));
    }
    // the row steps
    const rowPx = 0.85 * TEX * (T.h / (f.tile.hgt * TEX));
    const away = isAway(f);
    const occP = away ? 0.9 : 0.95;
    const facing = [-f.onx * 0.82, 0.45, -f.onz * 0.82];
    const aisle = f.ring % 6 === 0 ? [T.w / 2 - 4, T.w / 2 + 4] : null;
    if (aisle) {
      const p = P(0.5, 0.5);
      const vis = sunVis(p[0] + f.n[0] * 0.3, p[1] + 0.5, p[2] + f.n[2] * 0.3);
      const lt = lightVec(f.n[0], f.n[1], f.n[2], f.occ, M.flood, vis);
      const cl = toLin([92, 92, 96]);
      a.fillStyle = strLin([cl[0] * lt[0], cl[1] * lt[1], cl[2] * lt[2]]);
      a.fillRect(T.x + Math.round(aisle[0]), T.y, 8, T.h);
    }
    for (let ry = T.h - 2, row = 0; ry > 3; ry -= rowPx, row++) {
      a.fillStyle = 'rgba(0,0,0,0.32)';
      a.fillRect(T.x, T.y + Math.round(ry), T.w, 1);
      const off = row % 2 ? 2.5 : 0;
      for (let sx = 1.5 + off; sx < T.w - 1.5; sx += 5) {
        if (aisle && sx > aisle[0] - 2 && sx < aisle[1] + 2) continue;
        if (R() > occP) continue;
        const px = Math.round(sx + (R() - 0.5) * 1.6), py = Math.round(ry - (R() * 1.2));
        const u = px / T.w, v = 1 - py / T.h;
        const p = P(clamp(u), clamp(v));
        const vis = sunVis(p[0] + f.n[0] * 0.3, p[1] + 1.15, p[2] + f.n[2] * 0.3);
        const lt = lightVec(facing[0], facing[1], facing[2], Math.min(1, f.occ + 0.1), M.flood * 1.1, vis);
        const body = toLin(pick(R, away ? FAN_AWAY : FAN_HOME));
        a.fillStyle = strLin([body[0] * lt[0], body[1] * lt[1], body[2] * lt[2]]);
        a.fillRect(T.x + px - 2, T.y + py - 6, 4, 6);
        const hr = R();
        const headC = toLin(hr < 0.55 ? SKIN[(R() * SKIN.length) | 0] : hr < 0.85 ? HAIR[(R() * HAIR.length) | 0] : pick(R, away ? FAN_AWAY : FAN_HOME));
        a.fillStyle = strLin([headC[0] * lt[0], headC[1] * lt[1], headC[2] * lt[2]]);
        a.fillRect(T.x + px - 1, T.y + py - 8, 3, 2);
      }
    }
  }

  // ================================================================ pitch markings
  const LINES = [];
  function lineSeg(x0, z0, x1, z1, w = 0.12) {
    const dx = x1 - x0, dz = z1 - z0, l = Math.hypot(dx, dz), nx = (-dz / l) * w / 2, nz = (dx / l) * w / 2;
    LINES.push([[x0 + nx, z0 + nz], [x1 + nx, z1 + nz], [x1 - nx, z1 - nz], [x0 - nx, z0 - nz]]);
  }
  function lineArc(cx, cz, r, a0, a1, n, w = 0.12) {
    for (let k = 0; k < n; k++) {
      const t0 = a0 + ((a1 - a0) * k) / n, t1 = a0 + ((a1 - a0) * (k + 1)) / n, ri = Math.max(0, r - w / 2), ro = r + w / 2;
      LINES.push([[cx + ri * Math.cos(t0), cz + ri * Math.sin(t0)], [cx + ro * Math.cos(t0), cz + ro * Math.sin(t0)], [cx + ro * Math.cos(t1), cz + ro * Math.sin(t1)], [cx + ri * Math.cos(t1), cz + ri * Math.sin(t1)]]);
    }
  }
  lineSeg(-PL, -PW, PL, -PW); lineSeg(PL, -PW, PL, PW); lineSeg(PL, PW, -PL, PW); lineSeg(-PL, PW, -PL, -PW);
  lineSeg(0, -PW, 0, PW);
  lineArc(0, 0, 9.15, 0, TAU, 72);
  lineArc(0, 0, 0.11, 0, TAU, 8, 0.22);
  for (const sg of [-1, 1]) {
    const gx = sg * PL;
    lineSeg(gx, -20.16, gx - sg * 16.5, -20.16); lineSeg(gx - sg * 16.5, -20.16, gx - sg * 16.5, 20.16); lineSeg(gx - sg * 16.5, 20.16, gx, 20.16);
    lineSeg(gx, -9.16, gx - sg * 5.5, -9.16); lineSeg(gx - sg * 5.5, -9.16, gx - sg * 5.5, 9.16); lineSeg(gx - sg * 5.5, 9.16, gx, 9.16);
    const spx = gx - sg * 11, ang = Math.acos(5.5 / 9.15);
    lineArc(spx, 0, 0.11, 0, TAU, 8, 0.22);
    if (sg > 0) lineArc(spx, 0, 9.15, PI - ang, PI + ang, 26); else lineArc(spx, 0, 9.15, -ang, ang, 26);
  }
  lineArc(PL, PW, 1, PI, 1.5 * PI, 6); lineArc(-PL, PW, 1, -0.5 * PI, 0, 6); lineArc(PL, -PW, 1, 0.5 * PI, PI, 6); lineArc(-PL, -PW, 1, 0, 0.5 * PI, 6);

  // the teams lined up for the walk-out, facing the main stand (+z)
  const FIGS = [];
  (function () {
    const R = mulberry(77);
    const zl = 12.5;
    for (let i = 0; i < 11; i++) FIGS.push({ x: -13.2 + i * 1.12, z: zl + (R() - 0.5) * 0.25, kit: i === 0 ? TEAMS.home.gk : TEAMS.home.kit, skin: SKIN[(R() * 5) | 0], ph: R() * 6 });
    for (let i = 0; i < 3; i++) FIGS.push({ x: -1.15 + i * 1.15, z: zl + 0.1, kit: REF_KIT, skin: SKIN[(R() * 5) | 0], ph: R() * 6 });
    for (let i = 0; i < 11; i++) FIGS.push({ x: 2.1 + i * 1.12, z: zl + (R() - 0.5) * 0.25, kit: i === 10 ? TEAMS.away.gk : TEAMS.away.kit, skin: SKIN[(R() * 5) | 0], ph: R() * 6 });
  })();

  // ================================================================ camera
  function makeCam(pos, tgt, fov) {
    const fx = tgt[0] - pos[0], fy = tgt[1] - pos[1], fz = tgt[2] - pos[2];
    const fl = Math.hypot(fx, fy, fz);
    const f0 = fx / fl, f1 = fy / fl, f2 = fz / fl;
    let r0 = -f2, r2 = f0; const rl = Math.hypot(r0, r2); r0 /= rl; r2 /= rl;
    const u0 = -r2 * f1, u1 = r2 * f0 - r0 * f2, u2 = r0 * f1;
    return { px: pos[0], py: pos[1], pz: pos[2], f0, f1, f2, r0, r2, u0, u1, u2, F: W / 2 / Math.tan((fov * DEG) / 2), yaw: Math.atan2(f2, f0), pitch: Math.asin(f1), near: 0.6 };
  }
  const CAMP = { th0: 212, th1: 221, r0: 69, r1: 65.5, h0: 31.5, h1: 30.5, p0: 11.5, p1: 12.5, fov: 77 };
  function beautyCam(t) {
    const k = clamp(t / 42);
    const th = (lerp(CAMP.th0, CAMP.th1, k) + (CFG.camFlip ? 180 : 0)) * DEG;
    const r = lerp(CAMP.r0, CAMP.r1, k);
    const h = lerp(CAMP.h0, CAMP.h1, k) + 0.35 * Math.sin(t * 0.37);
    const pd = lerp(CAMP.p0, CAMP.p1, k) * DEG;
    const pos = [r * Math.cos(th), h, r * Math.sin(th)];
    const c = makeCam(pos, [pos[0] - Math.cos(th) * Math.cos(pd) * 100, h - Math.sin(pd) * 100, pos[2] - Math.sin(th) * Math.cos(pd) * 100], CAMP.fov);
    c.sky = true;
    return c;
  }
  function channelCam(u) {
    return makeCam([-4 + 0.32 * u, 20, 58], [-1.8 + 0.4 * u, 1.5, 4], 46);
  }
  const TMP = [0, 0, 0];
  function toCam(c, x, y, z) {
    const dx = x - c.px, dy = y - c.py, dz = z - c.pz;
    return [dx * c.r0 + dz * c.r2, dx * c.u0 + dy * c.u1 + dz * c.u2, dx * c.f0 + dy * c.f1 + dz * c.f2];
  }
  function proj(c, x, y, z) {
    const dx = x - c.px, dy = y - c.py, dz = z - c.pz;
    const zc = dx * c.f0 + dy * c.f1 + dz * c.f2;
    if (zc < c.near) return null;
    const xc = dx * c.r0 + dz * c.r2, yc = dx * c.u0 + dy * c.u1 + dz * c.u2;
    TMP[0] = W / 2 + (c.F * xc) / zc; TMP[1] = H / 2 - (c.F * yc) / zc; TMP[2] = zc;
    return TMP;
  }
  function clipProject(c, P3) {
    // P3: camera-space points; returns flat screen coords [x0,y0,x1,y1,...] after clipping at the near plane
    const n = c.near;
    let any = false, all = true;
    for (const p of P3) { if (p[2] >= n) any = true; else all = false; }
    if (!any) return null;
    let pts = P3;
    if (!all) {
      const out = [];
      for (let i = 0; i < P3.length; i++) {
        const a = P3[i], b = P3[(i + 1) % P3.length], ain = a[2] >= n, bin = b[2] >= n;
        if (ain) out.push(a);
        if (ain !== bin) { const k = (n - a[2]) / (b[2] - a[2]); out.push([a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, n]); }
      }
      pts = out;
    }
    const S = new Array(pts.length * 2);
    for (let i = 0; i < pts.length; i++) { S[2 * i] = W / 2 + (c.F * pts[i][0]) / pts[i][2]; S[2 * i + 1] = H / 2 - (c.F * pts[i][1]) / pts[i][2]; }
    S.clipped = !all;
    return S;
  }
  function groundPath(g, c, pts, y = 0) {
    const P3 = pts.map((p) => toCam(c, p[0], y, p[1]));
    const S = clipProject(c, P3);
    if (!S) return false;
    g.moveTo(S[0], S[1]);
    for (let i = 2; i < S.length; i += 2) g.lineTo(S[i], S[i + 1]);
    g.closePath();
    return true;
  }

  // ================================================================ sky (painted once for the drifting camera)
  const SKY_MX = 380, SKY_MY = 120, SKY_H = 720;
  let SKY = null, SKY_REF = null;
  function skyLin(dx, dy, dz) {
    const el = Math.asin(clamp(dy, -1, 1));
    const cg = clamp(dx * SUN[0] + dy * SUN[1] + dz * SUN[2], -1, 1);
    const gam = Math.acos(cg);
    const hl = Math.hypot(dx, dz) || 1;
    const sunSide = (1 + (dx / hl) * Math.cos(SPHI) + (dz / hl) * Math.sin(SPHI)) / 2;
    const elp = Math.max(el, 0);
    let r, g, b;
    let cloud = 0, cr = 0, cgc = 0, cb = 0;
    const tpl = dy > 0.01 ? 1500 / dy : 0;
    const cx = dx * tpl, cz = dz * tpl;
    if (COND === 'day') {
      const t = Math.pow(elp / (PI / 2), 0.36);
      r = lerp(0.40, 0.03, t); g = lerp(0.54, 0.12, t); b = lerp(0.82, 0.5, t);
      const glow = 0.55 * Math.exp(-gam / 0.14) + 0.2 * Math.exp(-gam / 0.7);
      r += 1.0 * glow; g += 0.82 * glow; b += 0.58 * glow;
      if (dy > 0.012) {
        const n = fbm(cx / 2500 + 11.3, cz / 2500 - 4.2, 6);
        const fade = Math.exp(-tpl / 45000);
        cloud = sstep(0.52, 0.68, n) * fade;
        const n2 = fbm((cx + Math.cos(SPHI) * 380) / 2500 + 11.3, (cz + Math.sin(SPHI) * 380) / 2500 - 4.2, 4);
        const lit = clamp(0.55 + (n - n2) * 5.5);
        const core = sstep(0.6, 0.82, n);
        const k = 1 - 0.32 * core;
        cr = lerp(0.5, 1.22, lit) * k; cgc = lerp(0.55, 1.18, lit) * k; cb = lerp(0.66, 1.1, lit) * k;
        const far = clamp(tpl / 30000);
        cr = lerp(cr, r * 1.08, far); cgc = lerp(cgc, g * 1.08, far); cb = lerp(cb, b * 1.05, far);
      }
    } else if (COND === 'sunset') {
      const t = Math.pow(elp / (PI / 2), 0.34);
      const ss = sunSide * sunSide;
      let hr = lerp(0.46, 1.25, ss), hg = lerp(0.3, 0.52, ss), hb = lerp(0.38, 0.2, ss);
      const belt = sstep(0.01, 0.06, el) * (1 - sstep(0.12, 0.3, el)) * (1 - ss);
      const shadowBand = (1 - sstep(0.0, 0.035, el)) * (1 - ss);
      hr = lerp(hr, 0.2, shadowBand * 0.7); hg = lerp(hg, 0.21, shadowBand * 0.7); hb = lerp(hb, 0.32, shadowBand * 0.7);
      r = lerp(hr, 0.03, t) + belt * 0.12; g = lerp(hg, 0.055, t) + belt * 0.04; b = lerp(hb, 0.2, t) + belt * 0.08;
      const glow = 0.9 * Math.exp(-gam / 0.16) + 0.3 * Math.exp(-gam / 0.6);
      r += 1.2 * glow; g += 0.5 * glow; b += 0.18 * glow;
      if (dy > 0.012) {
        const n = fbm(cx / 5200 + 3.3, cz / 1700 - 1.2, 6);
        const fade = Math.exp(-tpl / 50000);
        cloud = sstep(0.54, 0.74, n) * 0.92 * fade;
        const core = sstep(0.6, 0.8, n);
        const n2 = fbm((cx + Math.cos(SPHI) * 500) / 5200 + 3.3, (cz + Math.sin(SPHI) * 500) / 1700 - 1.2, 4);
        const rim = clamp(0.35 + (n - n2) * 6) * (0.4 + 0.6 * ss);
        const br = 0.26, bgc = 0.15, bb = 0.26;
        cr = lerp(br, 1.55, rim) * (1 - 0.25 * core); cgc = lerp(bgc, 0.62, rim) * (1 - 0.25 * core); cb = lerp(bb, 0.36, rim) * (1 - 0.2 * core);
        const far = clamp(tpl / 32000);
        cr = lerp(cr, r, far); cgc = lerp(cgc, g, far); cb = lerp(cb, b, far);
      }
    } else {
      const t = Math.pow(elp / (PI / 2), 0.32);
      r = lerp(0.035, 0.004, t); g = lerp(0.026, 0.006, t); b = lerp(0.024, 0.012, t);
      if (dy > 0.005) {
        const n = fbm(cx / 1800 + 5.1, cz / 1800 + 2.7, 5);
        cloud = 0.94;
        const lift = 1 + 2.4 * Math.exp(-el / 0.09);
        cr = 0.013 * (0.5 + 1.0 * n) * lift; cgc = 0.011 * (0.5 + 1.0 * n) * lift; cb = 0.013 * (0.5 + 1.0 * n) * lift;
      }
    }
    if (el < 0) { const k = sstep(0, -0.06, el); r = lerp(r, r * 0.7, k); g = lerp(g, g * 0.7, k); b = lerp(b, b * 0.72, k); }
    r = lerp(r, cr, cloud); g = lerp(g, cgc, cloud); b = lerp(b, cb, cloud);
    return [r, g, b];
  }
  function buildSky() {
    const ref = beautyCam(21);
    SKY_REF = ref;
    const SW = W + 2 * SKY_MX, SH = SKY_H + SKY_MY;
    const hw = SW >> 1, hh = SH >> 1;
    const small = mk(hw, hh);
    const sc = small.getContext('2d');
    const id = sc.createImageData(hw, hh);
    const D = id.data;
    for (let y = 0; y < hh; y++) {
      const Y = -SKY_MY + 2 * y + 1;
      const vy = (H / 2 - Y) / ref.F;
      for (let x = 0; x < hw; x++) {
        const X = -SKY_MX + 2 * x + 1;
        const vx = (X - W / 2) / ref.F;
        let dx = ref.f0 + vx * ref.r0 + vy * ref.u0, dy = ref.f1 + vy * ref.u1, dz = ref.f2 + vx * ref.r2 + vy * ref.u2;
        const l = Math.hypot(dx, dy, dz); dx /= l; dy /= l; dz /= l;
        const c = skyLin(dx, dy, dz);
        const o = (y * hw + x) * 4;
        D[o] = tn(c[0]); D[o + 1] = tn(c[1]); D[o + 2] = tn(c[2]); D[o + 3] = 255;
      }
    }
    sc.putImageData(id, 0, 0);
    SKY = mk(SW, SH);
    const g = SKY.getContext('2d');
    g.imageSmoothingQuality = 'high';
    g.drawImage(small, 0, 0, SW, SH);
  }
  function drawSky(g, c) {
    let dyaw = c.yaw - SKY_REF.yaw; while (dyaw > PI) dyaw -= TAU; while (dyaw < -PI) dyaw += TAU;
    const ox = -c.F * dyaw, oy = c.F * (c.pitch - SKY_REF.pitch);
    g.drawImage(SKY, -SKY_MX + ox, -SKY_MY + oy);
  }

  // ================================================================ the scene
  const GLOW = mk(128, 128);
  (function () {
    const g = GLOW.getContext('2d');
    const gr = g.createRadialGradient(64, 64, 0, 64, 64, 64);
    gr.addColorStop(0, 'rgba(255,252,240,1)'); gr.addColorStop(0.08, 'rgba(255,250,236,0.75)'); gr.addColorStop(0.3, 'rgba(235,240,255,0.18)'); gr.addColorStop(1, 'rgba(220,230,255,0)');
    g.fillStyle = gr; g.fillRect(0, 0, 128, 128);
  })();
  const SOFT = mk(64, 64);
  (function () {
    const g = SOFT.getContext('2d');
    const gr = g.createRadialGradient(32, 32, 0, 32, 32, 32);
    gr.addColorStop(0, 'rgba(255,255,255,1)'); gr.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = gr; g.fillRect(0, 0, 64, 64);
  })();

  const GRASS = { a: toLin([84, 162, 58]), b: toLin([62, 132, 44]) };
  const PITCH_N = [0, 1, 0];
  function groundLight() {
    const vis = sunVis(0, 0.05, 0);
    return lightVec(0, 1, 0, 0.88, 1.55, vis);
  }
  let GL = null;
  function drawGround(g, c, t) {
    const L = GL;
    const ca = strLin([GRASS.a[0] * L[0], GRASS.a[1] * L[1], GRASS.a[2] * L[2]]);
    const cb = strLin([GRASS.b[0] * L[0], GRASS.b[1] * L[1], GRASS.b[2] * L[2]]);
    g.beginPath();
    groundPath(g, c, RING.map((p) => [p.x + p.nx * 0.6, p.z + p.nz * 0.6]));
    g.fillStyle = cb; g.fill();
    g.beginPath();
    for (let k = -11; k <= 11; k++) {
      if ((k & 1) === 0) continue;
      const x0 = k * 5.25 - 2.625, x1 = x0 + 5.25;
      groundPath(g, c, [[x0, -41.5], [x1, -41.5], [x1, 41.5], [x0, 41.5]]);
    }
    g.fillStyle = ca; g.fill();
    // the light on the grass: brighter away from the stands, a soft sheen far off
    g.save();
    g.beginPath(); groundPath(g, c, RING.map((p) => [p.x, p.z])); g.clip();
    const cen = proj(c, 0, 0, 0);
    if (cen) {
      const cx = cen[0], cy = cen[1];
      const ell = proj(c, 0, 0, -40);
      const ry = ell ? Math.max(60, Math.abs(cy - ell[1]) * 1.6) : 400;
      g.translate(cx, cy); g.scale(2.6, 1);
      const gr = g.createRadialGradient(0, 0, 0, 0, 0, ry);
      if (CFG.flood > 0) { gr.addColorStop(0, 'rgba(255,255,250,0.10)'); gr.addColorStop(0.7, 'rgba(255,255,250,0.02)'); gr.addColorStop(1, 'rgba(0,0,0,0.12)'); }
      else { gr.addColorStop(0, 'rgba(255,255,255,0.04)'); gr.addColorStop(1, 'rgba(0,0,0,0.10)'); }
      g.fillStyle = gr; g.fillRect(-ry * 2, -ry * 2, ry * 4, ry * 4);
    }
    g.restore();
    // darker towards the foot of the stands
    for (const [d0, d1, al] of [[-6, -3, 0.08], [-3, 0.6, 0.16]]) {
      g.beginPath();
      groundPath(g, c, RING.map((p) => [p.x + p.nx * d1, p.z + p.nz * d1]));
      groundPath(g, c, RING.map((p) => [p.x + p.nx * d0, p.z + p.nz * d0]).reverse());
      g.fillStyle = `rgba(0,0,0,${al})`; g.fill('evenodd');
    }
    // markings
    g.beginPath();
    for (const q of LINES) groundPath(g, c, q, 0.01);
    const lw = toLin([238, 240, 242]);
    g.fillStyle = strLin([lw[0] * L[0] * 0.9, lw[1] * L[1] * 0.9, lw[2] * L[2] * 0.9]);
    g.globalAlpha = 0.9; g.fill(); g.globalAlpha = 1;
    // wet grass: the lights mirrored in it
    if (CFG.rain) {
      g.save(); g.globalCompositeOperation = 'lighter';
      g.beginPath(); groundPath(g, c, RING.map((p) => [p.x, p.z])); g.clip();
      for (let i = 0; i < PODS.length; i += 1) {
        const P = PODS[i];
        const q = proj(c, P.x, -P.y, P.z);
        if (!q) continue;
        const x = q[0], y = q[1], z = q[2];
        if (x < -200 || x > W + 200 || y < -100 || y > H + 300) continue;
        const k = podFacing(c, P);
        if (k < 0.05) continue;
        const w = (c.F * 3.6) / z, h = (c.F * 26) / z;
        g.globalAlpha = 0.16 * k;
        g.drawImage(SOFT, x - w, y - h * 0.65, w * 2, h * 1.3);
      }
      g.restore();
    }
  }
  function podFacing(c, P) {
    let vx = c.px - P.x, vy = c.py - P.y, vz = c.pz - P.z; const l = Math.hypot(vx, vy, vz); vx /= l; vy /= l; vz /= l;
    const k = Math.max(0, vx * P.ax + vy * P.ay + vz * P.az);
    return k * k * k;
  }

  function faceColour(f, dist, emis) {
    const hz = 1 - Math.exp(-dist * CFG.hazeK);
    const c = emis || f.col;
    const r = lerp(c[0], CFG.haze[0], hz), gg = lerp(c[1], CFG.haze[1], hz), b = lerp(c[2], CFG.haze[2], hz);
    return `rgb(${tn(r)},${tn(gg)},${tn(b)})`;
  }
  const LED = toLin([226, 16, 30]), LED_W = toLin([250, 250, 250]), LED_D = toLin([120, 6, 14]);
  function ledLin(s, t, kind) {
    if (kind === 'ribbon') {
      const ph = (((s - t * 46) % 140) + 140) % 140;
      const sweep = Math.max(0, 1 - Math.abs(ph - 70) / 9);
      const base = Math.floor((s + t * 3) / 22) % 2 ? LED : LED_D;
      const k = 1.25;
      return [lerp(base[0], LED_W[0], sweep) * k, lerp(base[1], LED_W[1], sweep) * k, lerp(base[2], LED_W[2], sweep) * k];
    }
    const blk = ((((s + t * 5.5) % 18) + 18) % 18) < 9;
    const ph = (((s + t * 30) % 110) + 110) % 110;
    const sweep = Math.max(0, 1 - Math.abs(ph - 55) / 6);
    const base = blk ? LED : LED_D;
    const k = 1.15;
    return [lerp(base[0], LED_W[0], sweep * 0.8) * k, lerp(base[1], LED_W[1], sweep * 0.8) * k, lerp(base[2], LED_W[2], sweep * 0.8) * k];
  }
  const lerp2 = (S, i, j, k) => [lerp(S[2 * i], S[2 * j], k), lerp(S[2 * i + 1], S[2 * j + 1], k)];
  function polyPath(g, pts) { g.beginPath(); g.moveTo(pts[0][0], pts[0][1]); for (let i = 1; i < pts.length; i++) g.lineTo(pts[i][0], pts[i][1]); g.closePath(); }

  function drawFaceItem(g, c, it, t) {
    const f = it.f, S = it.S;
    g.beginPath(); g.moveTo(S[0], S[1]); for (let i = 2; i < S.length; i += 2) g.lineTo(S[i], S[i + 1]); g.closePath();
    let col;
    if (f.mat === 'board' && it.front) col = faceColour(f, it.d, ledLin(f.s, t, 'board'));
    else if (f.crowd && f.avg) {
      const hz = 1 - Math.exp(-it.d * CFG.hazeK);
      col = `rgb(${lerp(f.avg[0], HAZE_D[0], hz) | 0},${lerp(f.avg[1], HAZE_D[1], hz) | 0},${lerp(f.avg[2], HAZE_D[2], hz) | 0})`;
    } else col = faceColour(f, it.d);
    g.fillStyle = col; g.fill();
    g.strokeStyle = col; g.lineWidth = 1; g.stroke();
    if (S.clipped) return;
    if (f.crowd && f.tile) {
      const T = f.tile;
      const p0x = S[0], p0y = S[1], p1x = S[2], p1y = S[3], p3x = S[6], p3y = S[7];
      g.setTransform((p1x - p0x) / T.w, (p1y - p0y) / T.w, (p0x - p3x) / T.h, (p0y - p3y) / T.h, p3x, p3y);
      g.drawImage(ATLAS, T.x + 0.5, T.y + 0.5, T.w - 1, T.h - 1, -0.7, -0.7, T.w + 1.4, T.h + 1.4);
      g.setTransform(1, 0, 0, 1, 0, 0);
      const hz = 1 - Math.exp(-it.d * CFG.hazeK);
      if (hz > 0.025) {
        g.beginPath(); g.moveTo(S[0], S[1]); for (let i = 2; i < S.length; i += 2) g.lineTo(S[i], S[i + 1]); g.closePath();
        g.fillStyle = `rgba(${HAZE_D[0]},${HAZE_D[1]},${HAZE_D[2]},${hz.toFixed(3)})`; g.fill();
      }
    } else if (f.mat === 'fascia') {
      // the LED ribbon round the club level
      const a = lerp2(S, 0, 3, 0.38), b = lerp2(S, 1, 2, 0.38), cc = lerp2(S, 1, 2, 0.78), d = lerp2(S, 0, 3, 0.78);
      polyPath(g, [a, b, cc, d]);
      const lc = faceColour(f, it.d, ledLin(f.s, t, 'ribbon'));
      g.fillStyle = lc; g.fill(); g.strokeStyle = lc; g.lineWidth = 0.8; g.stroke();
    } else if (f.mat === 'roofBot') {
      g.beginPath(); g.moveTo(S[0], S[1]); g.lineTo(S[6], S[7]);
      g.strokeStyle = 'rgba(20,22,28,0.45)'; g.lineWidth = Math.max(1, Math.min(3, 900 / it.d)); g.stroke();
    } else if (f.mat === 'roofIn') {
      const a = lerp2(S, 0, 1, 0.22), b = lerp2(S, 0, 1, 0.78);
      const a2 = [lerp(a[0], lerp(S[6], S[4], 0.22), 0.55), lerp(a[1], lerp(S[7], S[5], 0.22), 0.55)];
      const b2 = [lerp(b[0], lerp(S[6], S[4], 0.78), 0.55), lerp(b[1], lerp(S[7], S[5], 0.78), 0.55)];
      polyPath(g, [a, b, b2, a2]);
      g.fillStyle = CFG.pods > 0 ? `rgba(255,252,238,${0.55 + 0.45 * CFG.pods})` : 'rgb(92,96,104)';
      g.fill();
    }
  }

  function drawGoal(g, c, sg) {
    const x = sg * PL, xb = sg * (PL + 2.1);
    const P = (X, Y, Z) => { const q = proj(c, X, Y, Z); return q ? [q[0], q[1], q[2]] : null; };
    const a = P(x, 0, -3.66), b = P(x, 2.44, -3.66), cc = P(x, 2.44, 3.66), d = P(x, 0, 3.66);
    const e = P(xb, 0, -3.66), f = P(xb, 1.6, -3.66), gq = P(xb, 1.6, 3.66), h = P(xb, 0, 3.66);
    if (!a || !b || !cc || !d || !e || !f || !gq || !h) return;
    const net = (pts, al) => { polyPath(g, pts); g.fillStyle = `rgba(235,238,245,${al})`; g.fill(); };
    net([b, cc, gq, f], 0.16); net([e, f, gq, h], 0.2); net([a, b, f, e], 0.14); net([d, cc, gq, h], 0.14);
    const lw = Math.max(1, (c.F * 0.12) / a[2]);
    g.strokeStyle = CFG.flood > 0 ? 'rgba(250,250,250,0.95)' : 'rgba(225,228,232,0.95)';
    g.lineWidth = lw; g.lineCap = 'round';
    g.beginPath(); g.moveTo(a[0], a[1]); g.lineTo(b[0], b[1]); g.lineTo(cc[0], cc[1]); g.lineTo(d[0], d[1]); g.stroke();
    g.lineWidth = Math.max(0.6, lw * 0.4);
    g.strokeStyle = 'rgba(230,232,238,0.5)';
    g.beginPath(); g.moveTo(b[0], b[1]); g.lineTo(f[0], f[1]); g.lineTo(e[0], e[1]); g.moveTo(cc[0], cc[1]); g.lineTo(gq[0], gq[1]); g.lineTo(h[0], h[1]); g.moveTo(f[0], f[1]); g.lineTo(gq[0], gq[1]); g.stroke();
  }

  function figLight() { return CFG.flood > 0 ? 1.0 : 0.82; }
  function drawFig(g, c, F, t) {
    const ft = proj(c, F.x, 0, F.z); if (!ft) return;
    const fx = ft[0], fy = ft[1], z = ft[2];
    const hd = proj(c, F.x, 1.82, F.z); if (!hd) return;
    const hx = hd[0], hy = hd[1];
    const ht = fy - hy;
    if (ht < 2.5) return;
    const w = (c.F * 0.5) / z;
    const k = figLight();
    const col = (cc, m = 1) => `rgb(${Math.min(255, cc[0] * k * m) | 0},${Math.min(255, cc[1] * k * m) | 0},${Math.min(255, cc[2] * k * m) | 0})`;
    const sway = Math.sin(t * 1.7 + F.ph) * 0.012 * ht;
    // shadows
    g.fillStyle = 'rgba(0,0,0,0.30)';
    g.beginPath(); g.ellipse(fx, fy, w * 0.75, w * 0.24, 0, 0, TAU); g.fill();
    if (CFG.flood > 0) {
      g.fillStyle = 'rgba(0,0,0,0.12)';
      for (const ang of [0.6, 2.5, 3.7, 5.6]) { g.beginPath(); g.ellipse(fx + Math.cos(ang) * w * 0.9, fy + Math.sin(ang) * w * 0.25, w * 1.0, w * 0.18, ang * 0.15, 0, TAU); g.fill(); }
    }
    const X = (fr) => lerp(fx, hx, fr) + sway * fr;
    const Y = (fr) => lerp(fy, hy, fr);
    const K = F.kit;
    // legs, socks
    g.fillStyle = col(K.socks, 0.9);
    g.fillRect(X(0.1) - w * 0.32, Y(0.3), w * 0.26, Y(0) - Y(0.3));
    g.fillRect(X(0.1) + w * 0.06, Y(0.3), w * 0.26, Y(0) - Y(0.3));
    g.fillStyle = col(F.skin, 0.95);
    g.fillRect(X(0.4) - w * 0.3, Y(0.44), w * 0.24, Y(0.3) - Y(0.44));
    g.fillRect(X(0.4) + w * 0.06, Y(0.44), w * 0.24, Y(0.3) - Y(0.44));
    // shorts
    g.fillStyle = col(K.shorts, 0.92);
    g.fillRect(X(0.5) - w * 0.36, Y(0.56), w * 0.72, Y(0.43) - Y(0.56));
    // arms
    g.fillStyle = col(F.skin, 0.9);
    g.fillRect(X(0.66) - w * 0.56, Y(0.8), w * 0.17, Y(0.54) - Y(0.8));
    g.fillRect(X(0.66) + w * 0.39, Y(0.8), w * 0.17, Y(0.54) - Y(0.8));
    g.fillStyle = col(K.sleeve);
    g.fillRect(X(0.75) - w * 0.57, Y(0.83), w * 0.19, Y(0.7) - Y(0.83));
    g.fillRect(X(0.75) + w * 0.38, Y(0.83), w * 0.19, Y(0.7) - Y(0.83));
    // shirt
    g.fillStyle = col(K.shirt);
    g.beginPath(); g.roundRect(X(0.7) - w * 0.4, Y(0.84), w * 0.8, Y(0.54) - Y(0.84), w * 0.12); g.fill();
    // head
    const hr = Math.max(0.8, ht * 0.072);
    g.fillStyle = col(F.skin);
    g.beginPath(); g.arc(X(0.92), Y(0.92), hr, 0, TAU); g.fill();
    g.fillStyle = 'rgba(28,22,20,0.9)';
    g.beginPath(); g.arc(X(0.95), Y(0.95), hr * 0.9, PI, TAU); g.fill();
  }

  function drawGlows(g, c, t) {
    g.save(); g.globalCompositeOperation = 'lighter';
    const flick = IS_NIGHT ? 1 : 0.75;
    for (const P of PODS) {
      const q = proj(c, P.x, P.y, P.z); if (!q) continue;
      const x = q[0], y = q[1], z = q[2];
      if (x < -300 || x > W + 300 || y < -300 || y > H + 300) continue;
      const k = podFacing(c, P);
      if (k < 0.02) continue;
      const r = (c.F * (IS_NIGHT ? 6.5 : 5)) / z;
      g.globalAlpha = Math.min(1, CFG.pods * 0.6 * k * flick);
      g.drawImage(GLOW, x - r, y - r, 2 * r, 2 * r);
      const r2 = (c.F * (IS_NIGHT ? 26 : 18)) / z;
      g.globalAlpha = CFG.pods * (IS_NIGHT ? 0.045 : 0.035) * k;
      g.drawImage(SOFT, x - r2, y - r2 * 0.8, 2 * r2, 1.6 * r2);
    }
    g.restore();
  }

  function drawRain(g, c, t) {
    g.save(); g.globalCompositeOperation = 'lighter'; g.lineCap = 'round';
    const layers = [
      { n: 1100, len: 14, sp: 1250, a: 0.07, w: 1, seed: 3 },
      { n: 520, len: 28, sp: 1850, a: 0.1, w: 1.3, seed: 5 },
      { n: 120, len: 64, sp: 2700, a: 0.11, w: 2.2, seed: 9 },
    ];
    for (const L of layers) {
      g.strokeStyle = `rgba(200,214,236,${L.a})`; g.lineWidth = L.w; g.beginPath();
      for (let i = 0; i < L.n; i++) {
        const x0 = hash(i, L.seed) * (W + 300) - 150, y0 = hash(i + 9999, L.seed) * (H + 240);
        const y = ((y0 + t * L.sp) % (H + 240)) - 120;
        const x = x0 + y * 0.12;
        g.moveTo(x, y); g.lineTo(x + 0.12 * L.len, y + L.len);
      }
      g.stroke();
    }
    // drops landing on the pitch
    const fr = Math.floor(t * 30);
    g.fillStyle = 'rgba(220,230,245,0.35)';
    for (let i = 0; i < 260; i++) {
      const gx = (hash(i, fr) - 0.5) * 112, gz = (hash(i + 777, fr) - 0.5) * 74;
      const q = proj(c, gx, 0.02, gz); if (!q) continue;
      const s = Math.max(0.8, (c.F * 0.05) / q[2]);
      g.fillRect(q[0], q[1], s * 1.6, s * 0.7);
    }
    g.restore();
  }

  function renderScene(g, c, t) {
    if (c.sky) { g.fillStyle = '#7f93b0'; g.fillRect(0, 0, W, H); drawSky(g, c); }
    else { g.fillStyle = '#0b0d12'; g.fillRect(0, 0, W, H); }
    drawGround(g, c, t);
    const items = [];
    for (const f of FACES) {
      const vx = c.px - f.c[0], vy = c.py - f.c[1], vz = c.pz - f.c[2];
      const dot = f.n[0] * vx + f.n[1] * vy + f.n[2] * vz;
      if (dot <= 0 && !f.two) continue;
      const P3 = [toCam(c, f.v[0][0], f.v[0][1], f.v[0][2]), toCam(c, f.v[1][0], f.v[1][1], f.v[1][2]), toCam(c, f.v[2][0], f.v[2][1], f.v[2][2]), toCam(c, f.v[3][0], f.v[3][1], f.v[3][2])];
      const S = clipProject(c, P3);
      if (!S) continue;
      let minx = 1e9, maxx = -1e9, miny = 1e9, maxy = -1e9;
      for (let i = 0; i < S.length; i += 2) { if (S[i] < minx) minx = S[i]; if (S[i] > maxx) maxx = S[i]; if (S[i + 1] < miny) miny = S[i + 1]; if (S[i + 1] > maxy) maxy = S[i + 1]; }
      if (maxx < -4 || minx > W + 4 || maxy < -4 || miny > H + 4) continue;
      items.push({ k: 0, f, S, d: Math.sqrt(vx * vx + vy * vy + vz * vz), front: dot > 0 });
    }
    for (const sg of [-1, 1]) { const dx = c.px - sg * PL, dy = c.py - 1, dz = c.pz; items.push({ k: 1, sg, d: Math.sqrt(dx * dx + dy * dy + dz * dz) - 1.5 }); }
    for (const F of FIGS) { const dx = c.px - F.x, dy = c.py - 0.9, dz = c.pz - F.z; items.push({ k: 2, F, d: Math.sqrt(dx * dx + dy * dy + dz * dz) }); }
    items.sort((a, b) => b.d - a.d);
    for (const it of items) {
      if (it.k === 0) drawFaceItem(g, c, it, t);
      else if (it.k === 1) drawGoal(g, c, it.sg);
      else drawFig(g, c, it.F, t);
    }
    if (CFG.pods > 0) drawGlows(g, c, t);
    if (CFG.rain) drawRain(g, c, t);
  }

  // ================================================================ UI helpers
  const FONT = 'Outfit';
  function setFont(g, w, s, ls) { g.font = `${w} ${s}px ${FONT}`; g.letterSpacing = `${ls || 0}px`; }
  function txt(g, s, x, y, o = {}) {
    setFont(g, o.w || 700, o.s || 24, o.ls || 0);
    g.textAlign = o.al || 'left';
    g.textBaseline = o.bl || 'alphabetic';
    g.fillStyle = o.c || '#fff';
    if (o.al === 'center' && o.ls) x += o.ls / 2;
    if (o.al === 'right' && o.ls) x += o.ls;
    g.fillText(s, x, y);
    return measure(g, s, o.w || 700, o.s || 24, o.ls || 0);
  }
  function measure(g, s, w, sz, ls) { setFont(g, w, sz, ls); return g.measureText(s).width - (ls || 0); }
  function shadowOn(g, blur = 18, a = 0.5, oy = 4) { g.shadowColor = `rgba(0,0,0,${a})`; g.shadowBlur = blur; g.shadowOffsetX = 0; g.shadowOffsetY = oy; }
  function shadowOff(g) { g.shadowColor = 'transparent'; g.shadowBlur = 0; g.shadowOffsetY = 0; }

  let FROST = null; // the frame's background, blurred, for the glass
  function glass(g, x, y, w, h, r, o = {}) {
    g.save();
    shadowOn(g, 46, 0.42, 16);
    g.beginPath(); g.roundRect(x, y, w, h, r); g.fillStyle = 'rgba(5,7,14,0.3)'; g.fill();
    shadowOff(g);
    g.clip();
    g.drawImage(FROST, 0, 0, W, H);
    g.fillStyle = o.tint || 'rgba(8,10,20,0.66)'; g.fillRect(x, y, w, h);
    const gr = g.createLinearGradient(0, y, 0, y + h);
    gr.addColorStop(0, 'rgba(255,255,255,0.11)'); gr.addColorStop(0.3, 'rgba(255,255,255,0.03)'); gr.addColorStop(1, 'rgba(255,255,255,0.0)');
    g.fillStyle = gr; g.fillRect(x, y, w, h);
    g.restore();
    g.beginPath(); g.roundRect(x + 0.75, y + 0.75, w - 1.5, h - 1.5, r); g.strokeStyle = o.stroke || 'rgba(255,255,255,0.16)'; g.lineWidth = 1.5; g.stroke();
  }

  const HOUSE = new Path2D('M31 75 L31 50 L54 31 L77 50 L77 75 Z');
  const PLAY = new Path2D('M49 53 L49 69 L63 61 Z');
  function tile(g, x, y, s, o = {}) {
    g.save();
    const gr = g.createLinearGradient(x, y, x + s, y + s); gr.addColorStop(0, VIOLET); gr.addColorStop(1, CORAL);
    g.beginPath(); g.roundRect(x, y, s, s, s * 0.24);
    if (o.shadow) shadowOn(g, s * 0.35, 0.45, s * 0.08);
    g.fillStyle = gr; g.fill();
    shadowOff(g);
    const rg = g.createRadialGradient(x + 0.28 * s, y + 0.18 * s, 0, x + 0.28 * s, y + 0.18 * s, 0.6 * s);
    rg.addColorStop(0, 'rgba(255,255,255,0.2)'); rg.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = rg; g.fill();
    if (o.shine !== undefined && o.shine > 0 && o.shine < 1) {
      g.save(); g.clip();
      const sx = x - s + o.shine * 3 * s;
      const sg = g.createLinearGradient(sx, y, sx + s * 0.6, y + s * 0.4);
      sg.addColorStop(0, 'rgba(255,255,255,0)'); sg.addColorStop(0.5, 'rgba(255,255,255,0.55)'); sg.addColorStop(1, 'rgba(255,255,255,0)');
      g.fillStyle = sg; g.fillRect(x, y, s, s);
      g.restore();
    }
    const wd = s * 0.62, k = wd / 51;
    const mx = x + (s - wd) / 2, my = y + (s - 49 * k) / 2;
    g.translate(mx - 28.5 * k, my - 28.5 * k); g.scale(k, k);
    g.lineJoin = 'round';
    g.fillStyle = '#fff'; g.strokeStyle = '#fff'; g.lineWidth = 5; g.fill(HOUSE); g.stroke(HOUSE);
    const gx0 = (x - mx) / k + 28.5, gy0 = (y - my) / k + 28.5;
    const cg = g.createLinearGradient(gx0, gy0, gx0 + s / k, gy0 + s / k); cg.addColorStop(0, VIOLET); cg.addColorStop(1, CORAL);
    g.fillStyle = cg; g.strokeStyle = cg; g.lineWidth = 2.6; g.fill(PLAY); g.stroke(PLAY);
    g.restore();
  }

  const IMG = {};
  function crest(g, side, cx, cy, size, a = 1) {
    const im = IMG[side]; if (!im) return;
    g.save(); g.globalAlpha *= a;
    shadowOn(g, size * 0.12, 0.5, size * 0.03);
    const s = size / Math.max(im.width, im.height);
    g.drawImage(im, cx - (im.width * s) / 2, cy - (im.height * s) / 2, im.width * s, im.height * s);
    g.restore();
  }

  // ---- player and manager pictures: FotMob's headshots, cut into circles once at the size they are shown
  const PHOTO = {}, BADGES = {};
  const shade = (h, k) => { const c = hex(h); return `rgb(${(c[0] * k) | 0},${(c[1] * k) | 0},${(c[2] * k) | 0})`; };
  function photoCircle(side, id, px) {
    if (!id || !PHOTO[id]) return null;
    px = Math.max(8, Math.round(px));
    const key = side + ':' + id + ':' + px;
    if (BADGES[key]) return BADGES[key];
    let src = PHOTO[id], sw = src.width, sh = src.height;
    while (sw >= px * 2.4) { // halve in steps: a clean, sharp small picture
      const c2 = mk(Math.round(sw / 2), Math.round(sh / 2)), g2 = c2.getContext('2d');
      g2.imageSmoothingQuality = 'high'; g2.drawImage(src, 0, 0, c2.width, c2.height);
      src = c2; sw = c2.width; sh = c2.height;
    }
    const K = TEAMS[side];
    const c = mk(px, px), g = c.getContext('2d');
    g.imageSmoothingQuality = 'high';
    const bg = g.createLinearGradient(0, 0, 0, px); bg.addColorStop(0, shade(K.c1, 0.9)); bg.addColorStop(1, K.c2);
    g.beginPath(); g.arc(px / 2, px / 2, px / 2, 0, TAU); g.fillStyle = bg; g.fill();
    g.save(); g.clip();
    const rg = g.createRadialGradient(px * 0.5, px * 0.18, 0, px * 0.5, px * 0.18, px * 0.8);
    rg.addColorStop(0, 'rgba(255,255,255,0.24)'); rg.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = rg; g.fillRect(0, 0, px, px);
    const d = px * 1.06;
    g.drawImage(src, (px - d) / 2, (px - d) / 2 + px * 0.045, d, (d * sh) / sw);
    g.restore();
    BADGES[key] = c;
    return c;
  }
  const initials = (name) => name.split(/[\s-]+/).filter(Boolean).map((w) => w[0]).slice(0, 2).join('').toUpperCase();
  function standIn(g, side, person, cx, cy, r, useInitials) {
    const K = TEAMS[side];
    const gr = g.createLinearGradient(0, cy - r, 0, cy + r); gr.addColorStop(0, K.c1); gr.addColorStop(1, K.c2);
    g.beginPath(); g.arc(cx, cy, r, 0, TAU); g.fillStyle = gr; g.fill();
    const rg = g.createRadialGradient(cx, cy - r * 0.6, 0, cx, cy - r * 0.6, r * 1.5);
    rg.addColorStop(0, 'rgba(255,255,255,0.22)'); rg.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = rg; g.fill();
    const label = useInitials ? initials(person.name || person.last || '') : String(person.n);
    txt(g, label, cx, cy + r * 0.05, { w: 800, s: Math.max(9, Math.round(r * (useInitials ? 0.66 : 0.82))), al: 'center', bl: 'middle', c: K.ink });
  }
  // a round headshot with a soft rim in the club's colour; a neat stand-in in its colours when there is no picture
  function headshot(g, side, person, cx, cy, r, o = {}) {
    if (!(r >= 1)) return false; // the first instant of a pop: nothing to draw yet
    const K = TEAMS[side];
    const rim = o.rim === undefined ? Math.max(1.5, r * 0.075) : o.rim;
    g.save();
    shadowOn(g, o.shadow === undefined ? r * 0.5 : o.shadow, 0.5, r * 0.1);
    g.beginPath(); g.arc(cx, cy, r + rim, 0, TAU); g.fillStyle = K.c1; g.fill();
    g.shadowColor = rgba(hex(K.c1), 0.65); g.shadowBlur = o.glow === undefined ? r * 0.45 : o.glow; g.shadowOffsetY = 0;
    g.fill();
    g.restore();
    const pc = photoCircle(side, person.id, o.px || r * 2);
    if (pc) g.drawImage(pc, cx - r, cy - r, 2 * r, 2 * r);
    else standIn(g, side, person, cx, cy, r, o.initials);
    g.beginPath(); g.arc(cx, cy, Math.max(0.5, r - 0.4), 0, TAU); g.lineWidth = Math.max(0.8, r * 0.035); g.strokeStyle = 'rgba(255,255,255,0.4)'; g.stroke();
    return !!pc;
  }

  function iconWeather(g, kind, cx, cy, s) {
    g.save();
    g.lineCap = 'round'; g.lineJoin = 'round';
    const cloud = (x, y, k, fill) => {
      g.beginPath();
      g.arc(x - 0.32 * k, y + 0.06 * k, 0.24 * k, PI * 0.5, PI * 1.5);
      g.arc(x - 0.05 * k, y - 0.12 * k, 0.3 * k, PI * 1.05, PI * 1.85);
      g.arc(x + 0.3 * k, y + 0.02 * k, 0.26 * k, PI * 1.4, PI * 0.5);
      g.closePath();
      g.fillStyle = fill; g.fill();
    };
    if (kind === 'sunny' || kind === 'cloud') {
      const sx = kind === 'cloud' ? cx - 0.18 * s : cx, sy = kind === 'cloud' ? cy - 0.16 * s : cy;
      g.strokeStyle = '#FFC94A'; g.lineWidth = s * 0.07;
      for (let i = 0; i < 8; i++) { const a = (i * PI) / 4; g.beginPath(); g.moveTo(sx + Math.cos(a) * 0.3 * s, sy + Math.sin(a) * 0.3 * s); g.lineTo(sx + Math.cos(a) * 0.44 * s, sy + Math.sin(a) * 0.44 * s); g.stroke(); }
      g.fillStyle = '#FFC94A'; g.beginPath(); g.arc(sx, sy, 0.2 * s, 0, TAU); g.fill();
      if (kind === 'cloud') cloud(cx + 0.12 * s, cy + 0.12 * s, s * 0.85, '#E9ECF4');
    } else if (kind === 'rain') {
      cloud(cx, cy - 0.12 * s, s, '#DCE2EE');
      g.strokeStyle = '#8FC2FF'; g.lineWidth = s * 0.07;
      for (let i = -1; i <= 1; i++) { g.beginPath(); g.moveTo(cx + i * 0.24 * s, cy + 0.2 * s); g.lineTo(cx + i * 0.24 * s - 0.07 * s, cy + 0.42 * s); g.stroke(); }
    }
    g.restore();
  }
  function iconWhistle(g, cx, cy, s, col) {
    g.save(); g.fillStyle = col; g.strokeStyle = col; g.lineWidth = s * 0.08; g.lineCap = 'round';
    g.beginPath(); g.arc(cx - 0.12 * s, cy + 0.08 * s, 0.28 * s, 0, TAU); g.fill();
    g.beginPath(); g.roundRect(cx - 0.12 * s, cy - 0.2 * s, 0.56 * s, 0.2 * s, 0.05 * s); g.fill();
    g.fillStyle = 'rgba(7,9,15,0.9)'; g.beginPath(); g.arc(cx - 0.12 * s, cy + 0.08 * s, 0.1 * s, 0, TAU); g.fill();
    g.lineWidth = s * 0.06; g.beginPath(); g.arc(cx - 0.47 * s, cy - 0.02 * s, 0.1 * s, 0, TAU); g.stroke();
    g.restore();
  }

  // ================================================================ the sequence
  // ================================================================ the kick-off caption (this mock-up's own part)
  // Modelled on the old broadcast caption in the user's recording: both crests fly in, the competition's trophy rises
  // behind them, a bar opens out with the teams, a tab above it changes, then it all closes back to the middle.
  // Whitebrook Road Sports' own drawing: no broadcaster's lettering or emblem; the trophies are our own drawings.
  const POP = window.POP;
  const MATCH = POP.match;
  const CY = 918, BAR_H = 88, R_CREST = 94, TAB_H = 52;   // the bar 88 px tall, as in the recording (60 px at 720p)
  const OPEN_L = 411, OPEN_R = 1509, BAR_L = 466, BAR_R = 1454;
  const BC = "'KhandM'";
  // The lettering, matched to the recording by measurement: Khand (free, SIL Open Font Licence) is the closest free
  // match to the broadcaster's own typeface, which isn't available to use. Weight 600 has the recording's stroke
  // (0.18 of the capital height); the capitals are 54% of the bar's height and the letters are set open (0.1 cap).
  const NAME = { w: 600, s: 70, ls: 4.8 };   // team names, stadium: capitals 48 px on the 88 px bar
  const TABT = { w: 600, s: 44, ls: 2.4 };   // the tab's words: capitals 30 px on the 52 px tab
  const capOf = (s) => s * 0.685;            // Khand's capital height
  const RED = '#E10A1E', RED_DEEP = '#B0061A';

  function fontBC(g, w, s, ls) { g.font = `${w} ${s}px ${BC}`; g.letterSpacing = `${ls || 0}px`; }
  function fontOut(g, w, s, ls) { g.font = `${w} ${s}px Outfit`; g.letterSpacing = `${ls || 0}px`; }

  // ---------------------------------------------------------------- the picture behind: the teams set for kick-off
  function placeTeams(mirror, kicksSide) {
    FIGS.length = 0;
    const R = mulberry(mirror ? 515 : 404);
    for (const side of ['home', 'away']) {
      const team = DATA[side], K = TEAMS[side];
      const left = (side === 'home') !== !!mirror; // this side's own half is on the left of the picture
      const dir = left ? -1 : 1;
      const kicks = side === (kicksSide || 'home');
      let striker = 0;
      for (const p of team.xi) {
        let X = dir * (PL - p.y * 59);
        let Z = (left ? 0.5 - p.x : p.x - 0.5) * 50 + (R() - 0.5) * 1.2;
        if (kicks && p.y > 0.8) { // the kick-off: one at the ball, the other beside it
          X = striker === 0 ? dir * 0.4 : dir * 0.6; Z = striker === 0 ? 0.4 : -2.2; striker++;
        } else if (Math.abs(X) < 10.5) {
          X = dir * (kicks ? Math.max(1.5, Math.abs(X)) : 10.5 + R() * 1.5);
        }
        FIGS.push({ x: X + (R() - 0.5) * 0.8, z: Z, kit: p.gk ? K.gk : K.kit, skin: SKIN[(R() * 6) | 0], ph: R() * 6 });
      }
    }
    FIGS.push({ x: 4.5, z: -7.5, kit: REF_KIT, skin: SKIN[1], ph: 1.3 });
    FIGS.push({ x: -16, z: -PW - 1.2, kit: REF_KIT, skin: SKIN[0], ph: 2.1 });
  }
  let curKey = null;
  function broadcastCam(t) {
    const d = 0.9 * Math.sin(t * 0.11);
    return makeCam([d, 22, 63], [d * 0.9, 0, -3], 60);
  }

  // ---------------------------------------------------------------- metal
  const SILVER = [[0, '#3f454c'], [0.1, '#aab2bb'], [0.24, '#ffffff'], [0.36, '#8e97a1'], [0.52, '#e6eaee'], [0.7, '#69717a'], [0.86, '#c7cdd3'], [1, '#353a40']];
  const GOLD = [[0, '#5e3604'], [0.14, '#c98d22'], [0.28, '#fff0a6'], [0.42, '#c1831b'], [0.58, '#f6cd5c'], [0.78, '#8a5a12'], [1, '#4f2e03']];
  function metal(g, x0, x1, stops, y0, y1) {
    const gr = g.createLinearGradient(x0, y0 || 0, x1, y1 || 0);
    for (const [o, c] of stops) gr.addColorStop(o, c);
    return gr;
  }
  function edge(g, a = 0.4, w = 1.2) { g.strokeStyle = `rgba(20,22,26,${a})`; g.lineWidth = w; g.stroke(); }
  function sym(pts) { // a closed outline from its left half (x <= 0), mirrored
    const p = new Path2D();
    p.moveTo(pts[0][0], pts[0][1]);
    for (let i = 1; i < pts.length; i++) p.lineTo(pts[i][0], pts[i][1]);
    for (let i = pts.length - 1; i >= 0; i--) p.lineTo(-pts[i][0], pts[i][1]);
    p.closePath();
    return p;
  }
  // a smooth body of revolution's outline: [y, halfWidth] pairs, filled with a metal across its width
  function body(g, rows, stops, u, o = {}) {
    const pts = [];
    for (let y = rows[0][0]; y <= rows[rows.length - 1][0] + 1e-6; y += 0.25) {
      let i = 0; while (i < rows.length - 2 && rows[i + 1][0] < y) i++;
      const [ya, wa] = rows[i], [yb, wb] = rows[i + 1];
      const k = smooth(clamp((y - ya) / (yb - ya || 1)));
      pts.push([-lerp(wa, wb, k) * u, y * u]);
    }
    const p = sym(pts);
    const wmax = Math.max(...rows.map((r) => r[1])) * u;
    g.fillStyle = metal(g, -wmax, wmax, stops);
    g.fill(p);
    if (o.shade !== false) { // darker towards the bottom of each part, lighter at the top
      const yb0 = rows[0][0] * u, yb1 = rows[rows.length - 1][0] * u;
      const sh = g.createLinearGradient(0, yb0, 0, yb1);
      sh.addColorStop(0, 'rgba(255,255,255,0.10)'); sh.addColorStop(0.55, 'rgba(0,0,0,0)'); sh.addColorStop(1, 'rgba(0,0,0,0.28)');
      g.fillStyle = sh; g.fill(p);
    }
    g.save(); g.strokeStyle = 'rgba(25,27,31,0.45)'; g.lineWidth = 1.1; g.stroke(p); g.restore();
    return p;
  }
  function ellipseLip(g, y, rx, ry, stops, u) {
    g.beginPath(); g.ellipse(0, y * u, rx * u, ry * u, 0, 0, TAU);
    g.fillStyle = metal(g, -rx * u, rx * u, stops); g.fill();
    g.strokeStyle = 'rgba(20,22,26,0.5)'; g.lineWidth = 1.1; g.stroke();
    g.beginPath(); g.ellipse(0, (y - ry * 0.25) * u, rx * 0.92 * u, ry * 0.55 * u, 0, PI, TAU);
    g.strokeStyle = 'rgba(255,255,255,0.55)'; g.lineWidth = 1.2; g.stroke();
  }
  function streak(g, x, y0, y1, w, a) { // a soft vertical highlight on a polished surface
    const gr = g.createLinearGradient(x - w, 0, x + w, 0);
    gr.addColorStop(0, 'rgba(255,255,255,0)'); gr.addColorStop(0.5, `rgba(255,255,255,${a})`); gr.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = gr; g.fillRect(x - w, y0, 2 * w, y1 - y0);
  }
  function handle(g, pts, width, stops, u) { // a cast handle: a thick stroked curve with a lit edge
    const p = new Path2D();
    p.moveTo(pts[0][0] * u, pts[0][1] * u);
    for (let i = 1; i + 2 < pts.length + 1; i += 3) p.bezierCurveTo(pts[i][0] * u, pts[i][1] * u, pts[i + 1][0] * u, pts[i + 1][1] * u, pts[i + 2][0] * u, pts[i + 2][1] * u);
    g.save(); g.lineCap = 'round'; g.lineJoin = 'round';
    g.strokeStyle = 'rgba(15,16,18,0.55)'; g.lineWidth = width * u + 2.2; g.stroke(p);
    const xs = pts.map((q) => q[0] * u); const x0 = Math.min(...xs), x1 = Math.max(...xs);
    g.strokeStyle = metal(g, x0 - 4, x1 + 4, stops, -6, 6); g.lineWidth = width * u; g.stroke(p);
    g.strokeStyle = 'rgba(255,255,255,0.45)'; g.lineWidth = Math.max(1, width * u * 0.22); g.translate(-width * u * 0.18, -width * u * 0.18); g.stroke(p);
    g.restore();
  }

  // ---------------------------------------------------------------- the trophies (our own drawings), one canvas each
  const TROPHY = {};
  const T_H = 520, T_TOP = 598, T3_H = 540;
  // per trophy [scale, dy, glint scale, top's drop]: each shows the Premier League trophy's amount of silver above the bar
  // (measured: 40k px) with its top level with the PL trophy's; the Carabao Cup, a wide bowl, stands 36 px lower so its
  // foot stays behind the bar, and the Europa League trophy is a touch smaller so its marble foot stays hidden behind the bar.
  const T3_FIT = { pl: [1.0, 0.0, 1.0, 0], facup: [0.96, -12.4, 0.94, 0], leaguecup: [0.504, 36.3, 0.52, 36], ucl: [0.751, -11.1, 0.74, 0], uel: [0.649, -3.2, 0.65, 0], uecl: [0.83, 4.3, 0.84, 0], generic: [0.643, 2.9, 0.66, 0] };
  function trophyCanvas(kind) {
    if (TROPHY[kind]) return TROPHY[kind];
    const c = mk(560, T_H + 20), g = c.getContext('2d');
    const u = T_H / 100;
    g.translate(280, 10);
    const draw = TROPHY_DRAW[kind] || TROPHY_DRAW.generic;
    ribbons(g, u, kind);
    draw(g, u);
    TROPHY[kind] = c;
    return c;
  }
  const malachite = (g, u, y0, y1, w0, w1) => {
    const p = sym([[-w0 * u, y0 * u], [-w1 * u, y1 * u]]);
    const gr = g.createLinearGradient(-w1 * u, 0, w1 * u, 0);
    gr.addColorStop(0, '#06261a'); gr.addColorStop(0.3, '#17614a'); gr.addColorStop(0.5, '#1f7a5c'); gr.addColorStop(0.7, '#0f4a37'); gr.addColorStop(1, '#041a12');
    g.fillStyle = gr; g.fill(p);
    g.save(); g.clip(p);
    const R = mulberry(9);
    for (let i = 0; i < 14; i++) { // the stone's bands
      g.beginPath(); const cx = (R() - 0.5) * w1 * 2 * u, cy = lerp(y0, y1, R()) * u, r = (3 + R() * 9) * u;
      g.ellipse(cx, cy, r * 1.8, r, R() * 0.6, 0, TAU);
      g.strokeStyle = `rgba(0,0,0,${0.12 + R() * 0.18})`; g.lineWidth = 1 + R() * 2.5; g.stroke();
      g.strokeStyle = `rgba(120,220,180,${0.05 + R() * 0.08})`; g.lineWidth = 1; g.stroke();
    }
    const sh = g.createLinearGradient(0, y0 * u, 0, y1 * u); sh.addColorStop(0, 'rgba(255,255,255,0.12)'); sh.addColorStop(1, 'rgba(0,0,0,0.35)');
    g.fillStyle = sh; g.fillRect(-w1 * u, y0 * u, 2 * w1 * u, (y1 - y0) * u);
    g.restore();
    g.strokeStyle = 'rgba(0,0,0,0.5)'; g.lineWidth = 1.2; g.stroke(p);
  };
  const plinth = (g, u, y0, y1, w0, w1, col) => {
    const p = sym([[-w0 * u, y0 * u], [-w1 * u, y1 * u]]);
    const gr = g.createLinearGradient(-w1 * u, 0, w1 * u, 0);
    gr.addColorStop(0, '#050506'); gr.addColorStop(0.32, col || '#2a2c31'); gr.addColorStop(0.5, '#3a3d43'); gr.addColorStop(0.75, '#141518'); gr.addColorStop(1, '#030304');
    g.fillStyle = gr; g.fill(p); g.strokeStyle = 'rgba(0,0,0,0.6)'; g.lineWidth = 1.2; g.stroke(p);
  };
  const band = (g, u, y0, y1, w0, w1, stops) => body(g, [[y0, w0], [y1, w1]], stops || SILVER, u, { shade: false });

  function ribbons(g, u, kind) {
    const top = kind === 'ucl' ? 66 : kind === 'uel' ? 58 : kind === 'pl' ? 45 : 52;
    const R = mulberry(31);
    for (const s of [-1, 1]) {
      [['#d10a1c', '#7d0410', 0], ['#ffffff', '#b9bec6', 1], ['#d10a1c', '#7d0410', 2]].forEach(([c1, c2, k]) => {
        const x0 = s * (14 + k * 3.2), w = 3.4;
        const p = new Path2D();
        const pts = []; for (let y = top; y <= 104; y += 2) pts.push([x0 + s * (k * 1.6 + (y - top) * (0.22 + k * 0.06)) + Math.sin(y * 0.21 + k * 1.7 + s) * 1.6, y]);
        p.moveTo(pts[0][0] * u, pts[0][1] * u);
        for (const [x, y] of pts) p.lineTo(x * u, y * u);
        for (let i = pts.length - 1; i >= 0; i--) { const [x, y] = pts[i]; p.lineTo((x + s * w * Math.cos(y * 0.21 + k)) * u, (y + 0.6) * u); }
        p.closePath();
        const gr = g.createLinearGradient((x0 - 4) * u, 0, (x0 + 8 * s) * u, 0); gr.addColorStop(0, c1); gr.addColorStop(0.5, c2); gr.addColorStop(1, c1);
        g.fillStyle = gr; g.fill(p); g.strokeStyle = 'rgba(0,0,0,0.25)'; g.lineWidth = 1; g.stroke(p);
      });
    }
    void R;
  }
  const TROPHY_DRAW = {
    // Premier League: silver cup with lion handles and a gold crown, on a green stone base
    pl(g, u) {
      malachite(g, u, 73, 98, 18.5, 23.5);
      band(g, u, 71.5, 74, 19.5, 19.5); band(g, u, 97, 100, 24.2, 24.6);
      body(g, [[63, 6.5], [67, 9], [71.6, 16.5]], SILVER, u);
      body(g, [[55, 4.6], [64, 4.4]], SILVER, u);
      body(g, [[58, 7.2], [59.6, 7.6], [61.2, 7]], GOLD, u);
      // handles (lions) behind the bowl's edge
      for (const s of [-1, 1]) {
        handle(g, [[s * 17, 28.5], [s * 28, 26], [s * 31, 37], [s * 23, 42], [s * 19.5, 45], [s * 17, 46.5], [s * 14.5, 47]], 3.1, GOLD, u);
      }
      const bowl = body(g, [[24.5, 19], [28, 20.4], [36, 19.6], [46, 14], [53, 7.6], [56.5, 5]], SILVER, u);
      g.save(); g.clip(bowl);
      for (let i = -6; i <= 6; i++) { // fluting on the lower bowl
        g.beginPath(); g.moveTo(i * 3.2 * u, 39 * u); g.quadraticCurveTo(i * 2.3 * u, 49 * u, i * 0.7 * u, 56 * u);
        g.strokeStyle = 'rgba(30,34,38,0.38)'; g.lineWidth = 1.4; g.stroke();
        g.beginPath(); g.moveTo((i * 3.2 + 1.1) * u, 39 * u); g.quadraticCurveTo((i * 2.3 + 0.8) * u, 49 * u, (i * 0.7 + 0.3) * u, 56 * u);
        g.strokeStyle = 'rgba(255,255,255,0.28)'; g.lineWidth = 1; g.stroke();
      }
      g.beginPath(); g.moveTo(-20 * u, 37.5 * u); g.lineTo(20 * u, 37.5 * u); g.strokeStyle = 'rgba(40,44,50,0.5)'; g.lineWidth = 1.5; g.stroke();
      streak(g, -9 * u, 24 * u, 56 * u, 3.2 * u, 0.55); streak(g, 12 * u, 26 * u, 50 * u, 1.6 * u, 0.25);
      g.restore();
      // lions' heads where the handles meet the rim: a full mane, a muzzle, two eyes
      for (const s of [-1, 1]) {
        const hx = s * 25 * u, hy = 27.4 * u;
        g.save(); g.translate(hx, hy);
        const mane = new Path2D();
        for (let k = 0; k <= 28; k++) { const a = (k / 28) * TAU, rr = (k % 2 ? 4.3 : 5.2) * u; k ? mane.lineTo(Math.cos(a) * rr, Math.sin(a) * rr * 1.08) : mane.moveTo(Math.cos(a) * rr, Math.sin(a) * rr * 1.08); }
        mane.closePath();
        g.fillStyle = metal(g, -5.5 * u, 5.5 * u, GOLD, -5.5 * u, 5.5 * u); g.fill(mane); g.strokeStyle = 'rgba(80,45,5,0.55)'; g.lineWidth = 1; g.stroke(mane);
        g.beginPath(); g.ellipse(0, 0.3 * u, 3.1 * u, 3.4 * u, 0, 0, TAU); g.fillStyle = metal(g, -3 * u, 3 * u, [[0, '#a8711a'], [0.4, '#ffe08a'], [1, '#8a5a12']], -3 * u, 3 * u); g.fill();
        g.beginPath(); g.ellipse(0, 1.7 * u, 1.6 * u, 1.2 * u, 0, 0, TAU); g.fillStyle = 'rgba(110,65,10,0.55)'; g.fill();
        g.beginPath(); g.arc(-1.1 * u, -0.6 * u, 0.5 * u, 0, TAU); g.arc(1.1 * u, -0.6 * u, 0.5 * u, 0, TAU); g.fillStyle = 'rgba(55,30,4,0.85)'; g.fill();
        g.restore();
      }
      ellipseLip(g, 24.5, 19.6, 2.1, SILVER, u);
      body(g, [[17.5, 12.6], [20, 14.6], [23.4, 15.6]], SILVER, u); // lid
      // crown: red cap, gold band, five points with pearls
      g.beginPath(); g.ellipse(0, 12.5 * u, 11.5 * u, 9 * u, 0, PI, TAU); g.fillStyle = metal(g, -12 * u, 12 * u, [[0, '#4a0309'], [0.4, '#b3162a'], [0.6, '#d0233a'], [1, '#3d0207']]); g.fill();
      const tips = [[-12, 5.6], [-6.2, 3.2], [0, 0.8], [6.2, 3.2], [12, 5.6]];
      for (const [x, y] of tips) {
        const p = new Path2D(); p.moveTo((x - 2.6) * u, 13.6 * u); p.quadraticCurveTo((x - 2.2) * u, (y + 4) * u, x * u, (y + 1.4) * u); p.quadraticCurveTo((x + 2.2) * u, (y + 4) * u, (x + 2.6) * u, 13.6 * u); p.closePath();
        g.fillStyle = metal(g, (x - 3) * u, (x + 3) * u, GOLD, 0, 0); g.fill(p); g.strokeStyle = 'rgba(70,40,4,0.6)'; g.lineWidth = 1; g.stroke(p);
        g.beginPath(); g.arc(x * u, y * u, 1.45 * u, 0, TAU); g.fillStyle = metal(g, (x - 1.5) * u, (x + 1.5) * u, [[0, '#f6f1e2'], [0.5, '#ffffff'], [1, '#b9b2a0']], (y - 1.5) * u, (y + 1.5) * u); g.fill();
      }
      const bandP = sym([[-12.6 * u, 13 * u], [-13.4 * u, 18 * u]]);
      g.fillStyle = metal(g, -14 * u, 14 * u, GOLD); g.fill(bandP); g.strokeStyle = 'rgba(70,40,4,0.6)'; g.lineWidth = 1; g.stroke(bandP);
      [[-8.6, '#c1121f'], [-2.9, '#1a4fbf'], [2.9, '#c1121f'], [8.6, '#1a4fbf']].forEach(([x, c]) => { g.beginPath(); g.ellipse(x * u, 15.5 * u, 1.3 * u, 1.6 * u, 0, 0, TAU); g.fillStyle = c; g.fill(); g.strokeStyle = 'rgba(255,240,190,0.7)'; g.lineWidth = 0.8; g.stroke(); });
    },
    // FA Cup: the classic silver cup with a lid, two big looped handles, on a black base
    facup(g, u) {
      plinth(g, u, 78, 99, 17, 21);
      band(g, u, 77, 79, 17.6, 17.6); band(g, u, 97.5, 100, 21.4, 21.6);
      body(g, [[69, 5.5], [73, 9.5], [77.2, 15]], SILVER, u);
      body(g, [[61, 4], [69.5, 4.2]], SILVER, u);
      for (const s of [-1, 1]) handle(g, [[s * 17, 33], [s * 34, 30], [s * 37, 46], [s * 27, 51], [s * 22, 53], [s * 19, 54], [s * 16, 54]], 2.9, SILVER, u);
      const bowl = body(g, [[31, 18.5], [36, 21], [45, 20.5], [55, 13], [61.5, 5]], SILVER, u);
      g.save(); g.clip(bowl); streak(g, -8 * u, 31 * u, 61 * u, 3 * u, 0.55); streak(g, 10 * u, 33 * u, 56 * u, 1.5 * u, 0.25); g.restore();
      ellipseLip(g, 31, 19.2, 2.1, SILVER, u);
      body(g, [[19, 8.5], [24, 13.5], [30.5, 17]], SILVER, u); // lid
      body(g, [[8, 2.2], [11, 3.6], [14, 2.4], [16.5, 4.2], [19.5, 3]], SILVER, u); // finial
      g.beginPath(); g.arc(0, 6.6 * u, 2.6 * u, 0, TAU); g.fillStyle = metal(g, -3 * u, 3 * u, SILVER, -3 * u, 3 * u); g.fill(); g.strokeStyle = 'rgba(20,22,26,0.5)'; g.lineWidth = 1; g.stroke();
    },
    // League Cup: three handles, a tall lid with a ball on top, on a black base
    leaguecup(g, u) {
      plinth(g, u, 80, 99, 15, 18.5);
      band(g, u, 79, 81, 15.5, 15.5); band(g, u, 97.5, 100, 19, 19.2);
      body(g, [[70, 5], [75, 9], [79.3, 13.5]], SILVER, u);
      body(g, [[62, 3.6], [70.5, 3.8]], SILVER, u);
      for (const s of [-1, 1]) handle(g, [[s * 16, 36], [s * 30, 33], [s * 31, 48], [s * 21, 52], [s * 18, 54], [s * 16, 55], [s * 14, 55]], 2.6, SILVER, u);
      const bowl = body(g, [[34, 16.5], [40, 18.5], [50, 16], [58, 9], [62.5, 4.5]], SILVER, u);
      g.save(); g.clip(bowl); streak(g, -7 * u, 34 * u, 62 * u, 2.8 * u, 0.55); g.restore();
      handle(g, [[0, 38], [7, 40], [7, 50], [0, 51], [-7, 50], [-7, 40], [0, 38]], 1.8, SILVER, u); // the front handle
      ellipseLip(g, 34, 17, 2, SILVER, u);
      body(g, [[14, 6], [20, 10], [27, 13.5], [33.6, 15.5]], SILVER, u);
      g.beginPath(); g.arc(0, 10.5 * u, 4 * u, 0, TAU); g.fillStyle = metal(g, -4 * u, 4 * u, SILVER, -4 * u, 4 * u); g.fill(); g.strokeStyle = 'rgba(20,22,26,0.5)'; g.lineWidth = 1; g.stroke();
    },
    // Champions League: a tall silver vase with very large handles
    ucl(g, u) {
      body(g, [[88, 10], [94, 12], [100, 12.6]], SILVER, u);
      plinth(g, u, 92, 99, 11.6, 12.4, '#2c2e35');
      body(g, [[72, 4.6], [80, 4], [88.3, 9.6]], SILVER, u);
      for (const s of [-1, 1]) handle(g, [[s * 13, 20], [s * 46, 18], [s * 46, 62], [s * 22, 68], [s * 15, 70], [s * 11, 70], [s * 8, 69]], 4.6, SILVER, u);
      const v = body(g, [[16, 16.5], [24, 11], [34, 11.5], [50, 16.5], [62, 13], [72.5, 5]], SILVER, u);
      g.save(); g.clip(v); streak(g, -6 * u, 16 * u, 72 * u, 2.8 * u, 0.6); streak(g, 9 * u, 30 * u, 66 * u, 1.4 * u, 0.25); g.restore();
      ellipseLip(g, 16, 17, 2.2, SILVER, u);
    },
    // Europa League: no handles; a wide fluted cup on a slim stem and a stepped base
    uel(g, u) {
      body(g, [[84, 12], [88, 12.6]], SILVER, u);
      body(g, [[88, 15], [93, 16]], SILVER, u);
      body(g, [[93, 17.6], [100, 18.4]], SILVER, u);
      body(g, [[58, 4.6], [70, 3.6], [84.2, 6]], SILVER, u);
      const cup = body(g, [[9, 27], [15, 24], [30, 17], [45, 10], [58.3, 5]], SILVER, u);
      g.save(); g.clip(cup);
      for (let i = -9; i <= 9; i++) { g.beginPath(); g.moveTo(i * 3 * u, 9 * u); g.quadraticCurveTo(i * 2 * u, 34 * u, i * 0.5 * u, 58 * u); g.strokeStyle = i % 2 ? 'rgba(30,34,38,0.35)' : 'rgba(255,255,255,0.3)'; g.lineWidth = 1.3; g.stroke(); }
      streak(g, -7 * u, 9 * u, 58 * u, 3 * u, 0.5); g.restore();
      ellipseLip(g, 9, 27.4, 2.6, SILVER, u);
    },
    // any other competition: a two-handled cup on a black base
    generic(g, u) {
      plinth(g, u, 78, 99, 15, 19);
      band(g, u, 77, 79, 15.4, 15.4);
      body(g, [[66, 5], [72, 8.5], [77.3, 13]], SILVER, u);
      body(g, [[58, 4], [66.5, 4.2]], SILVER, u);
      for (const s of [-1, 1]) handle(g, [[s * 18, 30], [s * 33, 28], [s * 34, 44], [s * 22, 48], [s * 19, 50], [s * 16, 51], [s * 13, 52]], 2.8, SILVER, u);
      const bowl = body(g, [[26, 20], [32, 21.5], [44, 17], [54, 9], [58.5, 4.5]], SILVER, u);
      g.save(); g.clip(bowl); streak(g, -8 * u, 26 * u, 58 * u, 3 * u, 0.55); g.restore();
      ellipseLip(g, 26, 20.5, 2.3, SILVER, u);
    },
  };
  TROPHY_DRAW.uecl = TROPHY_DRAW.generic;

  // ---------------------------------------------------------------- crest medallions (drawn once a side)
  const MEDAL = {};
  // the crest's own bounds (its drawn pixels) and its main colour, to fill the circle edge to edge
  function crestLook(im) {
    const c0 = mk(im.width, im.height), g0 = c0.getContext('2d'); g0.drawImage(im, 0, 0);
    const d = g0.getImageData(0, 0, im.width, im.height).data;
    let x0 = im.width, y0 = im.height, x1 = 0, y1 = 0;
    const bins = new Map();
    for (let y = 0; y < im.height; y++) for (let x = 0; x < im.width; x++) {
      const i = (y * im.width + x) * 4;
      if (d[i + 3] < 128) continue;
      if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
      const r = d[i], gg = d[i + 1], bb = d[i + 2], mx = Math.max(r, gg, bb), mn = Math.min(r, gg, bb);
      if (mx < 45 || mx - mn < 60) continue; // leave out black, white and greys: the crest's colour
      const k = ((r >> 5) << 6) | ((gg >> 5) << 3) | (bb >> 5);
      const e = bins.get(k) || [0, 0, 0, 0]; e[0]++; e[1] += r; e[2] += gg; e[3] += bb; bins.set(k, e);
    }
    let best = null; for (const e of bins.values()) if (!best || e[0] > best[0]) best = e;
    const colour = best ? `rgb(${(best[1] / best[0]) | 0},${(best[2] / best[0]) | 0},${(best[3] / best[0]) | 0})` : '#20305a';
    return { x0, y0, w: x1 - x0 + 1, h: y1 - y0 + 1, colour };
  }
  // The coin as the family's City v Spurs picture has it: dark glass, a lit blue-grey dome over its top with a light band
  // on its horizon and near black below it, a thin bright blue rim and a soft blue glow; the crest big in it (a dark
  // crest lit glossy in its own hue, as the picture's navy cockerel is), with a thin pale edge round it. Drawn at twice
  // its size (MS), so it stays sharp as it comes in big.
  const MS = 2;
  function hueOf(d) {
    let x = 0, y = 0, n = 0, sat = 0;
    for (let i = 0; i < d.length; i += 16) {
      if (d[i + 3] < 128) continue;
      const r = d[i] / 255, gg = d[i + 1] / 255, b = d[i + 2] / 255, mx = Math.max(r, gg, b), mn = Math.min(r, gg, b);
      const sv = mx === 0 ? 0 : (mx - mn) / mx;
      sat += sv; n++;
      if (mx - mn < 0.04) continue;
      let h = mx === r ? ((gg - b) / (mx - mn)) % 6 : mx === gg ? (b - r) / (mx - mn) + 2 : (r - gg) / (mx - mn) + 4;
      h *= 60;
      x += Math.cos(h * DEG) * sv; y += Math.sin(h * DEG) * sv;
    }
    let h = Math.atan2(y, x) / DEG;
    if (h < 0) h += 360;
    return { h, s: n ? sat / n : 0 };
  }
  function crestReady(im) {
    const n = 600, pad = 10, c = mk(n, n), x = c.getContext('2d', { willReadFrequently: true });
    const k = Math.min(n / im.width, n / im.height), w = im.width * k, h = im.height * k;
    x.imageSmoothingQuality = 'high';
    x.drawImage(im, (n - w) / 2, (n - h) / 2, w, h);
    const d = x.getImageData(0, 0, n, n).data;
    let sum = 0, cnt = 0, x0 = n, y0 = n, x1 = 0, y1 = 0;
    for (let py = 0; py < n; py += 2) for (let px = 0; px < n; px += 2) {
      const i = (py * n + px) * 4;
      if (d[i + 3] < 100) continue;
      sum += (0.3 * d[i] + 0.59 * d[i + 1] + 0.11 * d[i + 2]) / 255; cnt++;
      if (px < x0) x0 = px; if (px > x1) x1 = px; if (py < y0) y0 = py; if (py > y1) y1 = py;
    }
    if (!cnt) { x0 = 0; y0 = 0; x1 = n; y1 = n; }
    if ((cnt ? sum / cnt : 1) < 0.3) {
      const hs = hueOf(d);
      let hue = hs.s < 0.15 ? 222 : hs.h;
      const sat = hs.s < 0.15 ? 14 : 50;
      if (hs.s >= 0.15 && hue >= 200 && hue <= 250) hue = Math.min(256, hue + 26);
      x.globalCompositeOperation = 'source-in';
      const gr = x.createLinearGradient(0, y0, 0, y1);
      gr.addColorStop(0, `hsl(${hue},${sat * 0.6}%,84%)`); gr.addColorStop(0.14, `hsl(${hue},${sat}%,54%)`);
      gr.addColorStop(0.42, `hsl(${hue},${sat}%,41%)`); gr.addColorStop(0.75, `hsl(${hue},${sat}%,27%)`); gr.addColorStop(1, `hsl(${hue},${sat}%,19%)`);
      x.fillStyle = gr; x.fillRect(0, 0, n, n);
      x.globalCompositeOperation = 'source-atop';
      const st = x.createLinearGradient(x0, 0, x1, 0);
      st.addColorStop(0, 'rgba(255,255,255,0)'); st.addColorStop(0.3, 'rgba(232,232,255,0.34)'); st.addColorStop(0.44, 'rgba(255,255,255,0)'); st.addColorStop(1, 'rgba(255,255,255,0)');
      x.fillStyle = st; x.fillRect(0, 0, n, n);
    }
    x.globalCompositeOperation = 'source-atop';
    const sh = x.createLinearGradient(0, 0, n, n);
    sh.addColorStop(0, 'rgba(255,255,255,0.2)'); sh.addColorStop(0.45, 'rgba(255,255,255,0.03)'); sh.addColorStop(1, 'rgba(0,0,0,0.16)');
    x.fillStyle = sh; x.fillRect(0, 0, n, n);
    x.globalCompositeOperation = 'source-over';
    const out = mk(n + 2 * pad, n + 2 * pad), o = out.getContext('2d');
    const sil = mk(n, n), sg = sil.getContext('2d');
    sg.drawImage(c, 0, 0); sg.globalCompositeOperation = 'source-in'; sg.fillStyle = 'rgb(214,226,255)'; sg.fillRect(0, 0, n, n);
    for (let i = 0; i < 16; i++) { const an = (i * PI) / 8; o.drawImage(sil, pad + Math.cos(an) * 4.2, pad + Math.sin(an) * 4.2); }
    o.drawImage(c, pad, pad);
    out.box = { x: pad + x0, y: pad + y0, w: Math.max(1, x1 - x0), h: Math.max(1, y1 - y0) };
    return out;
  }
  function medallion(side) {
    if (MEDAL[side]) return MEDAL[side];
    const R = R_CREST * MS, pad = 30 * MS, sz = 2 * (R + pad);
    const c = mk(sz, sz), g = c.getContext('2d');
    const cx = sz / 2, cy = sz / 2;
    // the glow round it, and the rim: a thin bright line, near white at the top left, blue at the foot
    const gl = g.createRadialGradient(cx, cy, R * 0.97, cx, cy, R * 1.12);
    gl.addColorStop(0, 'rgba(150,200,255,0.9)'); gl.addColorStop(0.35, 'rgba(100,160,255,0.36)'); gl.addColorStop(1, 'rgba(80,140,255,0)');
    g.fillStyle = gl; g.beginPath(); g.arc(cx, cy, R * 1.12, 0, TAU); g.fill();
    const rim = g.createLinearGradient(cx - R * 0.7, cy - R * 0.7, cx + R * 0.7, cy + R * 0.7);
    rim.addColorStop(0, '#e2f1ff'); rim.addColorStop(0.5, '#86b9ff'); rim.addColorStop(1, '#3f8bff');
    g.fillStyle = rim; g.beginPath(); g.arc(cx, cy, R, 0, TAU); g.fill();
    // the glass
    const r = R * 0.972, hz = cy + r * 0.2;
    g.save(); g.beginPath(); g.arc(cx, cy, r, 0, TAU); g.clip();
    const low = g.createLinearGradient(0, hz, 0, cy + r);
    low.addColorStop(0, '#050c11'); low.addColorStop(0.6, '#0a151b'); low.addColorStop(0.88, '#1b2532'); low.addColorStop(1, '#3a4258');
    g.fillStyle = low; g.fillRect(cx - r, cy - r, 2 * r, 2 * r);
    g.beginPath(); g.moveTo(cx - r, cy - r); g.lineTo(cx + r, cy - r); g.lineTo(cx + r, hz - r * 0.03);
    g.quadraticCurveTo(cx, hz + r * 0.05, cx - r, hz - r * 0.03); g.closePath();
    const dome = g.createLinearGradient(0, cy - r, 0, hz);
    dome.addColorStop(0, '#3e62a8'); dome.addColorStop(0.3, '#2f4f85'); dome.addColorStop(0.62, '#2d4a68'); dome.addColorStop(0.88, '#496677'); dome.addColorStop(1, '#58737f');
    g.fillStyle = dome; g.fill();
    const bl = g.createRadialGradient(cx - r * 0.55, cy - r * 0.45, 0, cx - r * 0.55, cy - r * 0.45, r * 0.8);
    bl.addColorStop(0, 'rgba(90,150,255,0.34)'); bl.addColorStop(1, 'rgba(90,150,255,0)');
    g.fillStyle = bl; g.fillRect(cx - r, cy - r, 2 * r, 2 * r);
    const ring = g.createRadialGradient(cx, cy, r * 0.86, cx, cy, r);
    ring.addColorStop(0, 'rgba(110,150,240,0)'); ring.addColorStop(1, 'rgba(110,150,240,0.42)');
    g.fillStyle = ring; g.fillRect(cx - r, cy - r, 2 * r, 2 * r);
    // the crest, big: as tall as the glass allows
    const im = IMG[side];
    if (im) {
      const cr = crestReady(im), b = cr.box, D = 2 * R, k = Math.min((D * 0.78) / b.w, (D * 0.86) / b.h);
      g.shadowColor = 'rgba(0,0,0,0.55)'; g.shadowBlur = D * 0.03; g.shadowOffsetY = D * 0.012;
      g.imageSmoothingQuality = 'high';
      g.drawImage(cr, cx - (b.x + b.w / 2) * k, cy - (b.y + b.h / 2) * k, cr.width * k, cr.height * k);
      g.shadowColor = 'transparent'; g.shadowBlur = 0; g.shadowOffsetY = 0;
    }
    const hl = g.createRadialGradient(cx - r * 0.5, cy - r * 0.62, 0, cx - r * 0.5, cy - r * 0.62, r * 0.6);
    hl.addColorStop(0, 'rgba(255,255,255,0.18)'); hl.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = hl; g.fillRect(cx - r, cy - r, 2 * r, 2 * r);
    g.restore();
    MEDAL[side] = c;
    return c;
  }
  // tilt: the circle turned about its upright axis (radians); glow: the gold light behind and over it (0..1);
  // sheen: a gold glint passing across (0..1 as it goes, 0 when none)
  function drawMedal(g, side, x, y, scale, alpha, sheen, tilt = 0, glow = 0) {
    if (alpha <= 0.001 || scale <= 0.01) return;
    const c = medallion(side), sz = c.width * scale / MS, r = R_CREST * scale;
    g.save(); g.globalAlpha = alpha;
    if (glow > 0.01) { // a blue halo round the circle
      g.save(); g.globalCompositeOperation = 'lighter';
      const hg = g.createRadialGradient(x, y, r * 0.7, x, y, r * 1.55);
      hg.addColorStop(0, `rgba(120,190,255,${(0.55 * glow).toFixed(3)})`); hg.addColorStop(0.45, `rgba(60,140,255,${(0.28 * glow).toFixed(3)})`); hg.addColorStop(1, 'rgba(40,110,255,0)');
      g.fillStyle = hg; g.fillRect(x - r * 1.6, y - r * 1.6, r * 3.2, r * 3.2);
      g.restore();
    }
    g.translate(x, y);
    const ct = Math.max(0.08, Math.cos(tilt));
    g.transform(ct, Math.sin(tilt) * 0.16, 0, 1, 0, 0); // turned: narrower, with a slight lean as it would in perspective
    g.imageSmoothingQuality = 'high';
    g.drawImage(c, -sz / 2, -sz / 2, sz, sz);
    // the light over the logo: a cool wash from the light's side, and a glint passing across
    g.beginPath(); g.arc(0, 0, r - 0.5, 0, TAU); g.clip();
    const lx = -r * 0.6 - Math.sin(tilt) * r * 0.8, ly = -r * 0.7;
    const wg = g.createRadialGradient(lx, ly, 0, lx, ly, r * 2.1);
    wg.addColorStop(0, `rgba(150,205,255,${(0.06 + 0.12 * glow).toFixed(3)})`); wg.addColorStop(0.55, `rgba(90,160,255,${(0.02 + 0.05 * glow).toFixed(3)})`); wg.addColorStop(1, 'rgba(80,150,255,0)');
    g.globalCompositeOperation = 'soft-light'; g.fillStyle = wg; g.fillRect(-r, -r, 2 * r, 2 * r);
    g.globalCompositeOperation = 'lighter';
    const wg2 = g.createRadialGradient(lx, ly, 0, lx, ly, r * 1.6);
    wg2.addColorStop(0, `rgba(140,200,255,${(0.03 + 0.08 * glow).toFixed(3)})`); wg2.addColorStop(1, 'rgba(80,150,255,0)');
    g.fillStyle = wg2; g.fillRect(-r, -r, 2 * r, 2 * r);
    if (sheen > 0 && sheen < 1) {
      const sx = -r * 1.7 + sheen * r * 3.4;
      const sg = g.createLinearGradient(sx - r * 0.22, -r * 0.6, sx + r * 0.22, r * 0.6);
      sg.addColorStop(0, 'rgba(200,230,255,0)'); sg.addColorStop(0.5, 'rgba(225,240,255,0.55)'); sg.addColorStop(1, 'rgba(200,230,255,0)');
      g.fillStyle = sg; g.fillRect(-r, -r, 2 * r, 2 * r);
    }
    g.restore();
  }

  // ---------------------------------------------------------------- light
  function flare(g, x, y, size, a, warm = true) {
    if (a <= 0.003) return;
    g.save(); g.globalCompositeOperation = 'lighter';
    const c0 = warm ? [255, 236, 190] : [235, 245, 255], c1 = warm ? [255, 176, 60] : [140, 190, 255];
    const rg = g.createRadialGradient(x, y, 0, x, y, size);
    rg.addColorStop(0, `rgba(${c0},${a})`); rg.addColorStop(0.18, `rgba(${c1},${a * 0.55})`); rg.addColorStop(1, `rgba(${c1},0)`);
    g.fillStyle = rg; g.fillRect(x - size, y - size, size * 2, size * 2);
    for (const [w, h] of [[size * 3.2, size * 0.035], [size * 0.035, size * 1.6]]) {
      const lg = g.createLinearGradient(x - w, y, x + w, y);
      if (h > w) { const vg = g.createLinearGradient(x, y - h, x, y + h); vg.addColorStop(0, `rgba(${c0},0)`); vg.addColorStop(0.5, `rgba(${c0},${a * 0.85})`); vg.addColorStop(1, `rgba(${c0},0)`); g.fillStyle = vg; g.fillRect(x - w, y - h, 2 * w, 2 * h); }
      else { lg.addColorStop(0, `rgba(${c0},0)`); lg.addColorStop(0.5, `rgba(${c0},${a * 0.85})`); lg.addColorStop(1, `rgba(${c0},0)`); g.fillStyle = lg; g.fillRect(x - w, y - h, 2 * w, 2 * h); }
    }
    g.restore();
  }
  function sparkle(g, x, y, s, a) { // a small four-pointed glint
    if (a <= 0.01) return;
    g.save(); g.globalCompositeOperation = 'lighter'; g.translate(x, y);
    const rg = g.createRadialGradient(0, 0, 0, 0, 0, s * 0.5); rg.addColorStop(0, `rgba(255,255,255,${a})`); rg.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = rg; g.fillRect(-s * 0.5, -s * 0.5, s, s);
    g.fillStyle = `rgba(255,250,235,${a})`;
    for (const r of [0, PI / 2]) { g.save(); g.rotate(r + PI / 4 * 0.15); g.beginPath(); g.moveTo(-s, 0); g.lineTo(0, -s * 0.05); g.lineTo(s, 0); g.lineTo(0, s * 0.05); g.closePath(); g.fill(); g.restore(); }
    g.restore();
  }

  // ---------------------------------------------------------------- the tab's and the bar's contents
  const LOGO = {};
  const COMP_NAME = { pl: 'PREMIER LEAGUE', facup: 'FA CUP', leaguecup: 'CARABAO CUP', ucl: 'CHAMPIONS LEAGUE', uel: 'EUROPA LEAGUE', uecl: 'CONFERENCE LEAGUE' };
  function logoCanvas(comp) { // the logo trimmed to what is drawn in it
    const key = 'logo:' + comp;
    if (LOGO[key]) return LOGO[key];
    const im = LOGO[comp]; if (!im) return null;
    const c0 = mk(im.width, im.height), g0 = c0.getContext('2d'); g0.drawImage(im, 0, 0);
    const d = g0.getImageData(0, 0, im.width, im.height).data;
    let x0 = im.width, y0 = im.height, x1 = 0, y1 = 0;
    for (let y = 0; y < im.height; y++) for (let x = 0; x < im.width; x++) if (d[(y * im.width + x) * 4 + 3] > 16) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; }
    const c = mk(x1 - x0 + 1, y1 - y0 + 1); c.getContext('2d').drawImage(im, -x0, -y0);
    LOGO[key] = c;
    return c;
  }
  // one item of the tab: { w, draw(g, x, cy) }
  function tabItems(g, kind, m) {
    const items = [];
    const text = (s, w, size, ls, col) => { fontBC(g, w, size, ls); const tw = g.measureText(s).width - ls; return { w: tw, draw: (x, cy) => { fontBC(g, w, size, ls); g.textAlign = 'left'; g.textBaseline = 'alphabetic'; g.fillStyle = col || '#fff'; g.fillText(s, x, cy + capOf(size) / 2); } }; };
    const house = (s) => ({ w: s, draw: (x, cy) => tile(g, x, cy - s / 2, s) });
    // a small football: white, its middle patch and seams (the scorer's mark, as the board's captions have it)
    const ball = (s) => ({ w: s, draw: (x, cy) => {
      const r = s / 2, cx = x + r, P = (k, d) => [cx + Math.sin(k * 2 * PI / 5) * d, cy - Math.cos(k * 2 * PI / 5) * d];
      g.save();
      g.beginPath(); g.arc(cx, cy, r - 0.6, 0, TAU); g.fillStyle = '#fff'; g.fill();
      g.lineWidth = Math.max(1, s * 0.05); g.strokeStyle = 'rgba(0,0,0,0.5)'; g.stroke();
      g.beginPath(); g.arc(cx, cy, r - 0.6, 0, TAU); g.clip();
      g.fillStyle = g.strokeStyle = '#15171d'; g.lineWidth = Math.max(1, s * 0.06);
      g.beginPath(); for (let k = 0; k < 5; k++) { const [px, py] = P(k, r * 0.4); if (k) g.lineTo(px, py); else g.moveTo(px, py); } g.closePath(); g.fill();
      for (let k = 0; k < 5; k++) {
        const [ax, ay] = P(k, r * 0.4), [bx, by] = P(k, r * 0.86);
        g.beginPath(); g.moveTo(ax, ay); g.lineTo(bx, by); g.stroke();
        g.beginPath(); g.arc(P(k, r * 1.08)[0], P(k, r * 1.08)[1], r * 0.3, 0, TAU); g.fill();
      }
      g.restore();
    } });
    if (kind === 'comp') {
      if (LOGO.mark) items.push(markItem(g, LOGO.mark));
      else items.push(pillItem(g, (MATCH.compName || COMP_NAME[m.comp || MATCH.comp] || '').toUpperCase(), logoCanvas(m.comp || MATCH.comp)));
    } else if (kind === 'brand') {
      items.push(house(34));
      fontOut(g, 800, 29, 0); const w1 = g.measureText('whitebrook road').width;
      items.push({ w: w1, draw: (x, cy) => { fontOut(g, 800, 29, 0); g.textAlign = 'left'; g.textBaseline = 'middle'; g.fillStyle = '#fff'; g.fillText('whitebrook road', x, cy + 1); } });
      fontOut(g, 800, 25, 0); const w2 = g.measureText('sports').width + 18;
      items.push({ w: w2, gap: 8, draw: (x, cy) => { g.beginPath(); g.roundRect(x, cy - 16, w2, 32, 5); const rg = g.createLinearGradient(0, cy - 16, 0, cy + 16); rg.addColorStop(0, RED); rg.addColorStop(1, RED_DEEP); g.fillStyle = rg; g.fill(); fontOut(g, 800, 25, 0); g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillStyle = '#fff'; g.fillText('sports', x + w2 / 2, cy + 0.5); } });
    } else if (kind === 'live') { items.push(house(30)); items.push(text('LIVE FROM', TABT.w, TABT.s, TABT.ls)); }
    else if (kind === 'second') { items.push(house(30)); items.push(text('SECOND HALF', TABT.w, TABT.s, TABT.ls)); }
    else if (kind === 'full') { items.push(house(30)); items.push(text('FULL TIME', TABT.w, TABT.s, TABT.ls)); }
    else if (kind === 'scorer') {
      // after a goal, a beat after the score: its scorer as the board names them (the name, the minute, (og) or (pen))
      const words = [m.scorer || '', m.goalMin || '', m.goalMark ? '(' + m.goalMark + ')' : ''].filter(Boolean).join(' ');
      items.push(ball(30)); items.push(text(words, TABT.w, TABT.s, 1));
    } else if (kind === 'goalscorer') {
      // a quick goal's (cfg.goal): the scorer's photo (else his side's crest) in a disc, the ball, the name and minute in
      // the tab's own lettering, then the assist when known, smaller and light blue, as the competition's pill has its words
      const pic = IMG.photo || IMG[m.side === 2 ? 'away' : 'home'];
      if (pic) items.push(discItem(g, pic, 44, !!IMG.photo));
      const words = [m.scorer || '', m.goalMin || '', m.goalMark ? '(' + m.goalMark + ')' : ''].filter(Boolean).join(' ');
      items.push(ball(30)); items.push(text(words, TABT.w, TABT.s, 1));
      if (m.assist) {
        const a = text('ASSIST', 600, 30, 1.6, '#a6d2ff'); a.gap = 22; items.push(a);
        const b = text(m.assist, TABT.w, 38, 1, '#d8ebff'); b.gap = 10; items.push(b);
      }
    }
    return items;
  }
  // the competition's name and logo sit straight on the tab (no box of their own, as the family asked), inside it
  const PILL_H = 40, PILL_S = 30;
  function pillFont(g) { g.font = `700 ${PILL_S}px BarlowSC`; g.letterSpacing = '0.6px'; }
  // the competition's own mark (broadcast/marks: its logo, then its name in its own lettering, white): its logo 34 px
  // tall on the 52 px tab, never wider than the tab can take
  const MARK_ICON = 96, MARK_MAXW = 600;
  function markItem(g, im) {
    let s = 34 / MARK_ICON;
    if (im.width * s > MARK_MAXW) s = MARK_MAXW / im.width;
    const mw = im.width * s, mh = im.height * s;
    return { w: mw, draw: (x, cy) => {
      g.save();
      g.shadowColor = 'rgba(0,10,40,0.7)'; g.shadowBlur = 2; g.shadowOffsetY = 1;
      g.imageSmoothingQuality = 'high';
      g.drawImage(im, x, cy - mh / 2, mw, mh);
      g.restore();
    } };
  }
  // a competition without its own mark: its logo first, on a white disc, then its name (the first word white, the rest
  // a light blue, capitals 21 px)
  function pillItem(g, name, lc) {
    pillFont(g);
    const words = name.split(' '), first = words[0] || '', rest = words.slice(1).join(' ');
    const w1 = g.measureText(first).width, w2 = rest ? g.measureText(' ' + rest).width : 0;
    const badge = lc ? PILL_H - 5 : 0, tx = lc ? badge + 10 : 0, w = tx + w1 + w2;
    return { w, draw: (x, cy) => {
      g.save();
      if (lc) {
        const bx = x + badge / 2, br = badge / 2;
        g.beginPath(); g.arc(bx, cy, br, 0, TAU);
        const wg = g.createLinearGradient(0, cy - br, 0, cy + br); wg.addColorStop(0, '#ffffff'); wg.addColorStop(1, '#dfe6f2');
        g.fillStyle = wg; g.fill(); g.lineWidth = 1.5; g.strokeStyle = 'rgba(10,30,80,0.8)'; g.stroke();
        const lh = br * 1.36, lw = (lc.width * lh) / lc.height, fit = Math.min(1, (br * 1.5) / lw);
        g.imageSmoothingQuality = 'high';
        g.drawImage(lc, bx - (lw * fit) / 2, cy - (lh * fit) / 2, lw * fit, lh * fit);
      }
      pillFont(g); g.textAlign = 'left'; g.textBaseline = 'alphabetic';
      g.shadowColor = 'rgba(0,10,40,0.7)'; g.shadowBlur = 2; g.shadowOffsetY = 1;
      const base = cy + 21 / 2;
      g.fillStyle = '#ffffff'; g.fillText(first, x + tx, base);
      if (rest) { g.fillStyle = '#a6d2ff'; g.fillText(' ' + rest, x + tx + w1, base); }
      g.restore();
    } };
  }
  // a round picture on the tab: a player's photo (filled, his face kept, from the top) or a crest (whole, on white)
  function discItem(g, im, s, photo) {
    return { w: s, draw: (x, cy) => {
      const r = s / 2, cx = x + r;
      g.save();
      g.beginPath(); g.arc(cx, cy, r, 0, TAU);
      const bg = g.createLinearGradient(0, cy - r, 0, cy + r); bg.addColorStop(0, '#ffffff'); bg.addColorStop(1, '#dfe6f2');
      g.fillStyle = bg; g.fill();
      g.save(); g.beginPath(); g.arc(cx, cy, r - 1.5, 0, TAU); g.clip();
      g.imageSmoothingQuality = 'high';
      if (photo) {
        const k = Math.max(s / im.width, s / im.height);
        g.drawImage(im, cx - (im.width * k) / 2, cy - r, im.width * k, im.height * k);
      } else {
        const k = Math.min((s * 0.74) / im.width, (s * 0.74) / im.height);
        g.drawImage(im, cx - (im.width * k) / 2, cy - (im.height * k) / 2, im.width * k, im.height * k);
      }
      g.restore();
      g.beginPath(); g.arc(cx, cy, r - 0.75, 0, TAU); g.lineWidth = 1.5; g.strokeStyle = 'rgba(166,210,255,0.9)'; g.stroke();
      g.restore();
    } };
  }
  function tabWidth(items) { let w = 0; items.forEach((it, i) => { w += it.w + (i ? (it.gap || 14) : 0); }); return Math.max(300, w + 60); }
  function drawTabContent(g, items, cy, a, blur) {
    if (a <= 0.01) return;
    let w = 0; items.forEach((it, i) => { w += it.w + (i ? (it.gap || 14) : 0); });
    let x = 960 - w / 2;
    g.save(); g.globalAlpha *= a; if (blur > 0.2) g.filter = `blur(${blur.toFixed(1)}px)`;
    items.forEach((it, i) => { if (i) x += it.gap || 14; it.draw(x, cy); x += it.w; });
    g.restore();
  }
  function barText(g, kind, m, cy, skew) {
    g.save();
    g.translate(960, cy); g.transform(1, 0, skew, 1, 0, 0); g.translate(-960, -cy);
    g.textBaseline = 'alphabetic'; g.fillStyle = '#fff';
    g.shadowColor = 'rgba(0,0,0,0.55)'; g.shadowBlur = 4; g.shadowOffsetY = 2;
    fontBC(g, NAME.w, NAME.s, NAME.ls);
    // a long name: a little narrower first (to 78%), then smaller as well, always within its room and centred on the bar
    const fit = (s, room) => { const tw = g.measureText(s).width - NAME.ls, k = tw > room ? room / tw : 1, kx = Math.max(0.78, k); return [kx, k / kx]; };
    const put = (s, x, room, align, dx) => {
      const [kx, ks] = fit(s, room);
      g.save(); g.translate(x, cy - 3); g.scale(kx * ks, ks); g.translate(0, capOf(NAME.s) / 2);
      g.textAlign = align; g.fillText(s, dx, 0);
      g.restore();
    };
    if (kind === 'vs' || kind === 'score') {
      const gap = kind === 'vs' ? 78 : 100;   // the names stand 38 px clear of the centre box
      const room = 960 - gap - (OPEN_L + R_CREST + 22);
      put(MATCH.home, 960 - gap, room, 'right', NAME.ls);
      put(MATCH.away, 960 + gap, room, 'left', 0);
    } else {
      put(MATCH.stadium, 960, OPEN_R - OPEN_L - 2 * (R_CREST + 22), 'center', NAME.ls / 2);
    }
    g.restore();
  }
  function centreBox(g, kind, m, cy, sc, bare) { // "V" between the teams, or the score (bare: the box alone)
    if (sc <= 0.01 || (kind !== 'vs' && kind !== 'score')) return;
    const score = kind === 'score';
    const w = score ? 124 : 76, h = BAR_H + 2;   // the recording's box: 77 x 90 at 1080p
    g.save(); g.translate(960, cy); g.scale(sc, sc);
    g.shadowColor = 'rgba(0,0,0,0.45)'; g.shadowBlur = 8; g.shadowOffsetY = 2;
    g.beginPath(); g.roundRect(-w / 2, -h / 2, w, h, 4);
    const bg = g.createLinearGradient(0, -h / 2, 0, h / 2); bg.addColorStop(0, '#ffffff'); bg.addColorStop(0.5, '#e9edf2'); bg.addColorStop(0.52, '#d3dae3'); bg.addColorStop(1, '#f4f6f9');
    g.fillStyle = bg; g.fill(); g.shadowColor = 'transparent';
    g.strokeStyle = 'rgba(10,20,50,0.35)'; g.lineWidth = 1.2; g.stroke();
    const fsz = score ? 60 : 52, fls = score ? 2 : 0;   // the V's capitals 36 px, as in the recording
    fontBC(g, 700, fsz, fls); g.textAlign = 'center'; g.textBaseline = 'alphabetic'; g.fillStyle = '#0b1d4d';
    if (!bare) g.fillText(score ? `${m.score[0]}-${m.score[1]}` : 'V', fls / 2, capOf(fsz) / 2 + 0.5);
    g.restore();
  }
  function drawBar(g, x0, x1, cy) {
    if (x1 - x0 < 2) return;
    const top = cy - BAR_H / 2;
    g.save();
    g.beginPath(); g.rect(x0, top - 2, x1 - x0, BAR_H + 4); g.clip();
    g.shadowColor = 'rgba(0,0,0,0.5)'; g.shadowBlur = 16; g.shadowOffsetY = 5;
    const bg = g.createLinearGradient(0, top, 0, top + BAR_H);
    bg.addColorStop(0, '#2d55a6'); bg.addColorStop(0.07, '#1b3a80'); bg.addColorStop(0.45, '#0d2159'); bg.addColorStop(0.55, '#0a1a49'); bg.addColorStop(1, '#030b28');
    g.fillStyle = bg; g.fillRect(BAR_L, top, BAR_R - BAR_L, BAR_H);
    g.shadowColor = 'transparent';
    const ends = g.createLinearGradient(BAR_L, 0, BAR_R, 0); // lighter towards the middle
    ends.addColorStop(0, 'rgba(0,0,0,0.25)'); ends.addColorStop(0.5, 'rgba(90,140,255,0.12)'); ends.addColorStop(1, 'rgba(0,0,0,0.25)');
    g.fillStyle = ends; g.fillRect(BAR_L, top, BAR_R - BAR_L, BAR_H);
    g.fillStyle = 'rgba(190,215,255,0.65)'; g.fillRect(BAR_L, top, BAR_R - BAR_L, 2);
    g.fillStyle = 'rgba(0,0,0,0.6)'; g.fillRect(BAR_L, top + BAR_H - 2, BAR_R - BAR_L, 2);
    g.restore();
  }
  function drawTab(g, w, cy, rise) { // the dark tab on top of the bar; rise 0..1 slides it up from behind the bar
    const bot = cy - BAR_H / 2, top = bot - TAB_H + (1 - rise) * TAB_H;
    if (rise <= 0.01) return null;
    g.save();
    g.beginPath(); g.rect(0, 0, W, bot); g.clip();
    g.shadowColor = 'rgba(0,0,0,0.45)'; g.shadowBlur = 10; g.shadowOffsetY = -1;
    g.beginPath(); g.roundRect(960 - w / 2, top, w, TAB_H + 6, [7, 7, 0, 0]);
    const bg = g.createLinearGradient(0, top, 0, top + TAB_H);
    bg.addColorStop(0, '#4a4e57'); bg.addColorStop(0.08, '#2a2d34'); bg.addColorStop(0.5, '#15171c'); bg.addColorStop(1, '#0a0b0e');
    g.fillStyle = bg; g.fill(); g.shadowColor = 'transparent';
    g.fillStyle = 'rgba(255,255,255,0.35)'; g.fillRect(960 - w / 2 + 6, top + 1, w - 12, 1.5);
    g.restore();
    return { top, mid: top + TAB_H / 2, clipBottom: bot };
  }

  // ---------------------------------------------------------------- one pop-up, T seconds after it starts
  // Each moment's pages (the tab's words, the bar's) and when they change. After a goal the score under the competition,
  // then a beat later its tab turns to the scorer (as the family asked: no word for the moment); one with no scorer given
  // keeps the competition. Full time the final score, its tab turning to FULL TIME as the second half's turns to SECOND HALF.
  const KINDS = {
    kickoff: { pages: [['comp', 'vs'], ['brand', 'vs'], ['live', 'stadium']], steps: [[2.9, 'tab'], [4.2, 'flip']], close: 6.6 },
    restart: { pages: [['comp', 'score'], ['scorer', 'score']], steps: [[1.6, 'tab']], close: 4.4 },
    goal: { pages: [['comp', 'score']], steps: [], close: 4.4 },
    second: { pages: [['comp', 'score'], ['second', 'score']], steps: [[2.3, 'tab']], close: 4.4 },
    full: { pages: [['comp', 'score'], ['full', 'score']], steps: [[2.3, 'tab']], close: 4.4 },
    still: { pages: [['comp', 'vs']], steps: [], close: 9 },
  };
  // Slower and up longer, as the family asked: a moment comes in and goes at two-thirds speed (SLOW) and stays up two and a
  // half seconds more (HOLD). Every part is drawn on the design's own clock (warp), so the trophy, the page turns and the
  // lights keep together; the page turns while it is up come slower with it.
  const SLOW = 1.5, HOLD = 2.5, OPENED = 1.0;
  function closeAt(kind) { const tc = KINDS[kind].close; return kind === 'still' ? tc : OPENED * SLOW + (tc - OPENED) + HOLD; }
  function warp(kind, T) {
    const tc = KINDS[kind].close;
    if (kind === 'still') return T;
    const o = OPENED * SLOW, rc = closeAt(kind);
    if (T <= o) return T / SLOW;
    if (T <= rc) return OPENED + ((T - o) * (tc - OPENED)) / (rc - o);
    return tc + (T - rc) / SLOW;
  }
  // A goal, quick ('tick': the app's classic goal, cfg.goal): the same look without the kick-off opening, on its own clock
  // (no warp). The bar opens quickly between its crests with the score before the goal, the scoring side's number ticks up
  // (the old one out with ease-in, the new one in on a critically damped spring, a brief flash of the scorers' kit colour,
  // the box's small bump), the tab rises with the scorer (his photo, else the crest; the name and minute; the assist) and
  // is up three seconds, the trophy and the tab go back behind the bar, and at CLOSE the app takes the bar into its board's
  // place (cfg.handback; without it the crests close back to the middle as the others' do). Lighter motion (cfg.light):
  // every distance at 0.4 times, no flash, no glints. Only transforms and opacities change as it plays.
  const GT = {
    OPEN0: 0.06, OPEN1: 0.46, BAR0: 0.04, BAR1: 0.16, BOX0: 0.16, BOX1: 0.36, NAMES0: 0.22, NAMES1: 0.42, TROPHY0: 0.10, TROPHY1: 0.55,
    TICK_OUT0: 0.70, TICK_OUT1: 0.90, TICK_IN0: 0.76, TICK_IN1: 1.20, FLASH0: 0.70, FLASH_PEAK: 0.78, FLASH1: 1.04,
    BUMP0: 0.70, BUMP_PEAK: 0.80, BUMP1: 1.10, BUMP: 1.035, DIGIT_DY: 46,
    TAB0: 1.22, TAB1: 1.52, WORDS0: 1.30, WORDS1: 1.50, TAB_BACK0: 4.52, TAB_BACK1: 4.76, TROPHY_BACK0: 4.52, TROPHY_BACK1: 4.88,
    CLOSE: 4.96, LIGHT: 0.4,
  };
  window.GOAL_TIMES = GT;
  function popLen(m) { return m.kind === 'tick' ? GT.CLOSE + 0.62 : closeAt(m.kind) + (m.kind === 'still' ? 0.62 : 0.62 * SLOW); }
  // the whole pop-up's length in seconds, for the host (kickoff-host.js)
  window.POP_LEN = (kind) => (kind === 'tick' || KINDS[kind] ? popLen({ kind }) : 0);
  // where the pop-up starts to close (the app takes its bar from here into its board's place: cfg.handback)
  window.POP_CLOSE = (kind) => (kind === 'tick' ? GT.CLOSE : KINDS[kind] ? closeAt(kind) : 0);

  // ---------------------------------------------------------------- its layers (layers.js)
  // Every part is drawn once, when the pop-up is made ready, into a canvas of its own with its shadow and its glow (a
  // sprite); a frame then only places the sprites (a transform and an opacity each), so it is the compositor's work
  // alone, as the strap page's is. The trophy is drawn ready turned for each moment it is seen (a sprite each, the frame
  // only picks one); what changes as it plays (the crests' gold light, the tab's light) goes in small canvases of its own.
  const Lmul = LK.mul, LT = LK.T;
  const LM = (...ms) => ms.reduce((a, b) => Lmul(a, b));   // several in a row
  const SPR = {};
  const bake = (x, y, w, h, draw) => {
    const c = mk(Math.max(1, Math.ceil(w)), Math.max(1, Math.ceil(h))), g = c.getContext('2d');
    g.translate(-x, -y); draw(g);
    return { c, x, y };
  };
  const at = (s, M, a, blend) => { if (s) LK.put(s.c, Lmul(M, LT(s.x, s.y)), a, blend); };
  // a flare's three parts (the round glow and its two streaks), each at full strength: the frame sets how strong
  function flareBake(size, warm) {
    const key = 'fl:' + size + ':' + warm;
    if (SPR[key]) return SPR[key];
    const c0 = warm ? [255, 236, 190] : [235, 245, 255], c1 = warm ? [255, 176, 60] : [140, 190, 255];
    const rad = bake(-size - 1, -size - 1, 2 * size + 2, 2 * size + 2, (g) => {
      const rg = g.createRadialGradient(0, 0, 0, 0, 0, size);
      rg.addColorStop(0, `rgba(${c0},1)`); rg.addColorStop(0.18, `rgba(${c1},0.55)`); rg.addColorStop(1, `rgba(${c1},0)`);
      g.fillStyle = rg; g.fillRect(-size, -size, size * 2, size * 2);
    });
    const hw = size * 3.2, hh = size * 0.035, vw = size * 0.035, vh = size * 1.6;
    const hs = bake(-hw - 1, -hh - 1, 2 * hw + 2, 2 * hh + 2, (g) => {
      const lg = g.createLinearGradient(-hw, 0, hw, 0);
      lg.addColorStop(0, `rgba(${c0},0)`); lg.addColorStop(0.5, `rgba(${c0},0.85)`); lg.addColorStop(1, `rgba(${c0},0)`);
      g.fillStyle = lg; g.fillRect(-hw, -hh, 2 * hw, 2 * hh);
    });
    const vs = bake(-vw - 1, -vh - 1, 2 * vw + 2, 2 * vh + 2, (g) => {
      const vg = g.createLinearGradient(0, -vh, 0, vh);
      vg.addColorStop(0, `rgba(${c0},0)`); vg.addColorStop(0.5, `rgba(${c0},0.85)`); vg.addColorStop(1, `rgba(${c0},0)`);
      g.fillStyle = vg; g.fillRect(-vw, -vh, 2 * vw, 2 * vh);
    });
    return (SPR[key] = [rad, hs, vs]);
  }
  function flareL(x, y, size, a, warm = true) {
    if (a <= 0.003) return;
    for (const s of flareBake(size, warm)) at(s, LT(x, y), a, 'lighter');
  }
  const sparkleBake = (s) => SPR['sk:' + s] || (SPR['sk:' + s] = bake(-s - 2, -s - 2, 2 * s + 4, 2 * s + 4, (g) => sparkle(g, 0, 0, s, 1)));
  // the gold halo behind a crest, at its strongest (glow 1.2); the frame sets how strong
  function haloBake() {
    const r = R_CREST;
    return SPR.halo || (SPR.halo = bake(-r * 1.6 - 1, -r * 1.6 - 1, r * 3.2 + 2, r * 3.2 + 2, (g) => {
      const hg = g.createRadialGradient(0, 0, r * 0.7, 0, 0, r * 1.55);
      hg.addColorStop(0, 'rgba(120,190,255,0.66)'); hg.addColorStop(0.45, 'rgba(60,140,255,0.336)'); hg.addColorStop(1, 'rgba(40,110,255,0)');
      g.fillStyle = hg; g.fillRect(-r * 1.6, -r * 1.6, r * 3.2, r * 3.2);
    }));
  }
  // a crest's coin with the gold over it (a warm wash from the light's side, a glint passing): its own small canvas,
  // drawn again only when the light on it changes
  function medalCoin(side, sheen, tilt, glow) {
    const base = medallion(side), sz = base.width, r = R_CREST * MS;
    const c = LK.dyn('medal-' + side, sz, sz), g = c._g;
    const key = sheen.toFixed(3) + '|' + tilt.toFixed(4) + '|' + glow.toFixed(3);
    if (c._key === key) return c;
    c._key = key;
    g.setTransform(1, 0, 0, 1, 0, 0); g.globalCompositeOperation = 'source-over'; g.globalAlpha = 1;
    g.clearRect(0, 0, sz, sz);
    g.drawImage(base, 0, 0);
    g.save(); g.translate(sz / 2, sz / 2);
    g.beginPath(); g.arc(0, 0, r - 0.5, 0, TAU); g.clip();
    const lx = -r * 0.6 - Math.sin(tilt) * r * 0.8, ly = -r * 0.7;
    const wg = g.createRadialGradient(lx, ly, 0, lx, ly, r * 2.1);
    wg.addColorStop(0, `rgba(150,205,255,${(0.06 + 0.12 * glow).toFixed(3)})`); wg.addColorStop(0.55, `rgba(90,160,255,${(0.02 + 0.05 * glow).toFixed(3)})`); wg.addColorStop(1, 'rgba(80,150,255,0)');
    g.globalCompositeOperation = 'soft-light'; g.fillStyle = wg; g.fillRect(-r, -r, 2 * r, 2 * r);
    g.globalCompositeOperation = 'lighter';
    const wg2 = g.createRadialGradient(lx, ly, 0, lx, ly, r * 1.6);
    wg2.addColorStop(0, `rgba(140,200,255,${(0.03 + 0.08 * glow).toFixed(3)})`); wg2.addColorStop(1, 'rgba(80,150,255,0)');
    g.fillStyle = wg2; g.fillRect(-r, -r, 2 * r, 2 * r);
    if (sheen > 0 && sheen < 1) {
      const sx = -r * 1.7 + sheen * r * 3.4;
      const sg = g.createLinearGradient(sx - r * 0.22, -r * 0.6, sx + r * 0.22, r * 0.6);
      sg.addColorStop(0, 'rgba(200,230,255,0)'); sg.addColorStop(0.5, 'rgba(225,240,255,0.55)'); sg.addColorStop(1, 'rgba(200,230,255,0)');
      g.fillStyle = sg; g.fillRect(-r, -r, 2 * r, 2 * r);
    }
    g.restore();
    return c;
  }
  // The circles' turn about their upright axis, seen in perspective (the near side taller), as the family asked: as the
  // pop-up comes in both turn clearly but gently from left to right, looking left (24 degrees), round past face on to
  // looking right (16), back a touch and settled face on; and as they meet when it closes, each turning in towards the
  // middle (40). Above 0: its right side away from us (looking right).
  const YAW_IN = [[0, -24], [0.12, -22], [0.5, 16], [0.78, -4], [1.0, 0]];
  function keyed(keys, t) {
    if (t <= keys[0][0]) return keys[0][1];
    for (let i = 1; i < keys.length; i++) {
      if (t <= keys[i][0]) {
        const [t0, v0] = keys[i - 1], [t1, v1] = keys[i], u = (t - t0) / (t1 - t0);
        return v0 + (v1 - v0) * u * u * (3 - 2 * u);
      }
    }
    return keys[keys.length - 1][1];
  }
  // side: -1 home (on the left: turns in by looking right), 1 away
  const yawAt = (T, tc, side) => (keyed(YAW_IN, T) - side * 40 * eInOut3(ramp(tc + 0.1, tc + 0.5, T))) * DEG;
  // how far the eye is, in crest radii: near enough that the turn reads as one (the near side a fifth taller at 24 degrees)
  const EYE = 5;
  // how far a turned circle reaches to its right (dir 1) or left (-1) of its middle, in radii, as seen
  const reach = (yaw, dir) => Math.cos(yaw) / (1 + dir * Math.sin(yaw) / EYE);
  // the coin's edge, seen when it is turned: its rim's side, silver lit from above, darker below
  function edgeBake() {
    if (SPR.edge) return SPR.edge;
    const base = medallion('home'), sz = base.width, R = R_CREST * MS, c = mk(sz, sz), g = c.getContext('2d');
    const cx = sz / 2, cy = sz / 2;
    const gr = g.createLinearGradient(0, cy - R, 0, cy + R);
    gr.addColorStop(0, '#f2f6fc'); gr.addColorStop(0.35, '#b9c6da'); gr.addColorStop(0.7, '#6d7f9c'); gr.addColorStop(1, '#2c3a52');
    g.beginPath(); g.arc(cx, cy, R * 0.995, 0, TAU); g.fillStyle = gr; g.fill();
    g.lineWidth = R * 0.03; g.strokeStyle = 'rgba(10,18,32,0.85)'; g.stroke();
    return (SPR.edge = c);
  }
  // yaw: the circle's turn (radians, above 0 looking right); glow: the gold light behind and over it (0..1.2);
  // sheen: a gold glint passing across (0..1 as it goes, 0 when none)
  function medalLayers(side, x, y, scale, alpha, sheen, yaw, glow) {
    if (alpha <= 0.001 || scale <= 0.01) return;
    if (glow > 0.01) at(haloBake(), [scale, 0, 0, scale, x, y], alpha * glow / 1.2, 'lighter');
    // the coin's light moves with the turn in steps (each a redraw); the turn itself is the compositor's, smooth
    const towards = side === 'home' ? yaw : -yaw;   // turned towards the middle: the light from the outer side
    const c = medalCoin(side, sheen, Math.round(Math.max(0, towards) / 0.05) * 0.05, glow), h = c.width / 2, k = scale / MS;
    const m = Lmul([1, 0, 0, 1, x, y], [k, 0, 0, k, -h * k, -h * k]);
    const turn = { x, y, yaw, d: EYE * R_CREST * scale };
    // turned: its back's edge showing on the far side, as thick as the recording's rim
    if (Math.abs(yaw) > 0.02) LK.put(edgeBake(), m, alpha, '', false, { x, y, yaw, d: turn.d, z: -R_CREST * 0.17 * scale });
    LK.put(c, m, alpha, '', false, turn);
  }
  // the tab: its two ends and a column of its middle (stretched to any width), cut from one drawn at TAB_REF wide
  const TAB_REF = 400, TAB_M = 26;
  function tabBake() {
    if (SPR.tab) return SPR.tab;
    const bot = CY - BAR_H / 2, top = bot - TAB_H, x0 = 960 - TAB_REF / 2, x1 = 960 + TAB_REF / 2;
    const full = bake(x0 - TAB_M, top - TAB_M, TAB_REF + 2 * TAB_M, TAB_H + TAB_M, (g) => drawTab(g, TAB_REF, CY, 1));
    const cut = (sx, w) => {
      const c = mk(w, full.c.height);
      c.getContext('2d').drawImage(full.c, sx - full.x, 0, w, full.c.height, 0, 0, w, full.c.height);
      return { c, x: sx, y: full.y };
    };
    return (SPR.tab = { L: cut(x0 - TAB_M, TAB_M + 12), M: cut(959, 2), R: cut(x1 - 12, TAB_M + 12) });
  }
  function tabLayers(G, tw, rr) {
    const P = tabBake(), M = Lmul(G, LT(0, (1 - rr) * TAB_H));
    const xl = Math.round(960 - tw / 2), xr = xl + Math.round(tw);
    at(P.L, Lmul(M, LT(xl - (960 - TAB_REF / 2), 0)), 1);
    const mw = xr - xl - 24;
    if (mw > 0) LK.put(P.M.c, Lmul(M, [mw / 2, 0, 0, 1, xl + 12, P.M.y]), 1);
    at(P.R, Lmul(M, LT(xr - (960 + TAB_REF / 2), 0)), 1);
  }
  // the tab's words for a page, sharp and in steps of blur (they come in out of a blur on a change)
  const TABW = {};
  function tabContentBake(kind, m, lvl) {
    const key = 'tc:' + kind + ':' + lvl;
    if (SPR[key]) return SPR[key];
    const g0 = mk(8, 8).getContext('2d');
    let w = 0; tabItems(g0, kind, m).forEach((it, i) => { w += it.w + (i ? (it.gap || 14) : 0); });
    const mid = CY - BAR_H / 2 - TAB_H / 2, pad = 26;
    return (SPR[key] = bake(Math.floor(960 - w / 2 - pad), mid - TAB_H / 2 - pad, w + 2 * pad + 1, TAB_H + 2 * pad, (g) => drawTabContent(g, tabItems(g, kind, m), mid, 1, lvl)));
  }
  const blurLvl = (b) => (b > 0.2 ? Math.min(8, Math.round(b)) : 0);
  function tabSweep(G, tw, top, swapK) {
    const TW = 1000, c = LK.dyn('tabsweep', TW, TAB_H), g = c._g, ox = 960 - TW / 2;
    g.setTransform(1, 0, 0, 1, 0, 0); g.globalCompositeOperation = 'source-over'; g.clearRect(0, 0, TW, TAB_H);
    g.translate(-ox, 0);
    const sx = lerp(960 - tw / 2 - 80, 960 + tw / 2 + 80, clamp(swapK / 0.5));
    const sg = g.createLinearGradient(sx - 60, 0, sx + 60, 0); sg.addColorStop(0, 'rgba(255,255,255,0)'); sg.addColorStop(0.5, 'rgba(255,255,255,0.35)'); sg.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = sg; g.fillRect(960 - tw / 2, 0, tw, TAB_H);
    LK.put(c, Lmul(G, LT(ox, top)), 1, 'lighter');
  }
  const barTextBake = (kind, m) => SPR['bt:' + kind] || (SPR['bt:' + kind] = bake(BAR_L, CY - BAR_H / 2, BAR_R - BAR_L, BAR_H, (g) => {
    g.beginPath(); g.rect(BAR_L, CY - BAR_H / 2, BAR_R - BAR_L, BAR_H); g.clip();
    barText(g, kind, m, CY, 0);
  }));
  const centreBake = (kind, m) => SPR['cb:' + kind] || (SPR['cb:' + kind] = bake(960 - 62 - 24, CY - 45 - 24, 124 + 48, 90 + 48, (g) => centreBox(g, kind, m, CY, 1)));
  function bakeFixed() {
    SPR.bar = bake(BAR_L, CY - BAR_H / 2 - 2, BAR_R - BAR_L, BAR_H + 4, (g) => drawBar(g, BAR_L, BAR_R, CY));
    SPR.sheen = bake(-120, CY - BAR_H / 2, 240, BAR_H, (g) => {
      const sg = g.createLinearGradient(-120, 0, 120, 0);
      sg.addColorStop(0, 'rgba(255,255,255,0)'); sg.addColorStop(0.5, 'rgba(160,200,255,0.28)'); sg.addColorStop(1, 'rgba(255,255,255,0)');
      g.fillStyle = sg; g.fillRect(-120, CY - BAR_H / 2, 240, BAR_H);
    });
    const bx = 960 + 64;
    SPR.beamL = bake(bx - 16, 600, 32, 330, (g) => {
      const bg = g.createLinearGradient(bx - 16, 0, bx + 16, 0);
      bg.addColorStop(0, 'rgba(255,255,255,0)'); bg.addColorStop(0.5, 'rgba(255,255,255,0.75)'); bg.addColorStop(1, 'rgba(255,255,255,0)');
      g.fillStyle = bg; g.fillRect(bx - 16, 600, 32, 330);
    });
    SPR.beamC = bake(bx - 3, 600, 6, 330, (g) => {
      const cg = g.createLinearGradient(0, 600, 0, 930); cg.addColorStop(0, 'rgba(255,255,255,0)'); cg.addColorStop(0.35, 'rgba(255,255,255,0.85)'); cg.addColorStop(1, 'rgba(255,255,255,0)');
      g.fillStyle = cg; g.fillRect(bx - 2.5, 600, 5, 330);
    });
    haloBake(); tabBake();
    // the white frame, in the trophy's sprite size (0.75 of it on the screen once settled): its top 92 px under the
    // crown's top and 265 px wide on the screen, down behind the tab and the bar
    { const t0 = TROPHY_TOP0(), fw = 265 / 0.75, ft = t0 + 92 / 0.75, fb = t0 + 262 / 0.75, lw = 7 / 0.75;
      SPR.frame = bake(960 - fw / 2 - 20, ft - 20, fw + 40, fb - ft + 40, (g) => {
        g.shadowColor = 'rgba(0,0,0,0.35)'; g.shadowBlur = 6; g.shadowOffsetY = 2;
        const lg = g.createLinearGradient(0, ft, 0, fb); lg.addColorStop(0, '#ffffff'); lg.addColorStop(1, '#d5dbe6');
        g.strokeStyle = lg; g.lineWidth = lw; g.lineJoin = 'miter';
        g.beginPath(); g.moveTo(960 - fw / 2 + lw / 2, fb); g.lineTo(960 - fw / 2 + lw / 2, ft + lw / 2); g.lineTo(960 + fw / 2 - lw / 2, ft + lw / 2); g.lineTo(960 + fw / 2 - lw / 2, fb); g.stroke();
      }); }
    for (const [s, w] of [[220, true], [120, true], [150, true], [230, true], [90, true]]) flareBake(s, w);
  }
  function bakeMoment(m) {
    const K = KINDS[m.kind];
    const g0 = mk(8, 8).getContext('2d');
    for (const [tabKind, mainKind] of K.pages) {
      TABW[tabKind] = tabWidth(tabItems(g0, tabKind, m));
      for (let l = 0; l <= 8; l++) tabContentBake(tabKind, m, l);
      barTextBake(mainKind, m);
      if (mainKind === 'vs' || mainKind === 'score') centreBake(mainKind, m);
    }
  }

  // ---- the trophy, ready turned: the 3D model drawn once for each moment it is seen (every 1/30 s as it turns in and
  // away, every 1/10 s as it sways, the frame showing the two either side of the moment mixed), each scaled as the frame
  // drew it and cut to the box its pixels keep to; the frame only shows one or two of them
  let TSPR = null;
  const TROPHY_TOP0 = () => T_TOP + ((T3_FIT[MATCH.trophy || MATCH.comp] || T3_FIT.generic)[1] || 0);
  const trophyRot = (T, tc) => -0.7 * (1 - eOut3(ramp(0.12, 0.8, T))) + 0.07 * Math.sin(T * 0.75) + 0.8 * eIn3(ramp(tc + 0.12, tc + 0.55, T));
  async function trophySprites(kind3, tc) {
    const T3 = window.TROPHY3D, t0 = performance.now();
    const fit = T3_FIT[kind3] || T3_FIT.generic;
    const times = [];
    for (let i = 0; 0.14 + i / 30 < 0.8 - 1e-6; i++) times.push(0.14 + i / 30);
    for (let i = 0; 0.8 + i * 0.1 < tc + 0.12 - 1e-6; i++) times.push(0.8 + i * 0.1);
    for (let i = 0; tc + 0.12 + i / 30 < tc + 0.55 + 1e-6; i++) times.push(tc + 0.12 + i / 30);
    const render = (T) => T3.render(kind3, trophyRot(T, tc), 0, T);
    let cv = render(times[0]);
    const k = (T3_H * fit[0]) / (cv.height * 0.9), dw = cv.width * k, dh = cv.height * k;
    const X0 = 960 - dw / 2, Y0 = T_TOP - cv.height * 0.08 * k + fit[1];
    // the box: what is drawn at a dozen moments through the turn, a quarter size, with room to spare
    const pw = Math.ceil(dw / 4), ph = Math.ceil(dh / 4);
    const pg = mk(pw, ph).getContext('2d', { willReadFrequently: true });
    let bx0 = pw, by0 = ph, bx1 = -1, by1 = -1;
    for (let j = 0; j < 12; j++) {
      const T = times[Math.round((j * (times.length - 1)) / 11)];
      cv = render(T);
      pg.clearRect(0, 0, pw, ph); pg.drawImage(cv, 0, 0, pw, ph);
      const d = pg.getImageData(0, 0, pw, ph).data;
      for (let y = 0; y < ph; y++) for (let x = 0; x < pw; x++) if (d[(y * pw + x) * 4 + 3] > 1) { if (x < bx0) bx0 = x; if (x > bx1) bx1 = x; if (y < by0) by0 = y; if (y > by1) by1 = y; }
    }
    if (bx1 < 0) { bx0 = 0; by0 = 0; bx1 = pw; by1 = ph; }
    const SX = Math.floor(X0 + Math.max(0, bx0 * 4 - 20)), SY = Math.floor(Y0 + Math.max(0, by0 * 4 - 20));
    // (rising, it only goes down from here: nothing below the screen's foot is ever seen)
    const EX = Math.ceil(X0 + Math.min(dw, bx1 * 4 + 24)), EY = Math.ceil(Math.min(Y0 + Math.min(dh, by1 * 4 + 24), 1080));
    const list = [];
    for (let i = 0; i < times.length; i++) {
      cv = render(times[i]);
      const c = mk(EX - SX, EY - SY), g = c.getContext('2d');
      g.imageSmoothingQuality = 'high';
      g.drawImage(cv, X0 - SX, Y0 - SY, dw, dh);
      list.push({ t: times[i], c, x: SX, y: SY });
      if (i % 6 === 5) await new Promise((r) => setTimeout(r, 0));
    }
    TSPR = { list };
    const ms = performance.now() - t0;
    if (window.BX) BX.log('trophy: ' + list.length + ' turns of ' + (EX - SX) + 'x' + (EY - SY) + ' drawn in ' + ms.toFixed(0) + ' ms');
    window.TROPHY_SPRITES = { n: list.length, w: EX - SX, h: EY - SY, ms };
  }
  // The turns are never on the page themselves: the one (or two, mixed) for the moment is copied into one small canvas,
  // which is all the compositor sees. Each turn a layer of its own (93 of them, about 79 MB) froze the Streamer for
  // seconds at a time as each was handed to its GPU the first time it showed.
  function trophyLayers(T, trA, M) {
    const L = TSPR.list;
    let i = 0; while (i < L.length - 1 && L[i + 1].t <= T) i++;
    const A = L[i], B = L[Math.min(i + 1, L.length - 1)];
    let top = A, under = null, f = 0;
    if (B !== A && T > A.t) {
      f = clamp((T - A.t) / (B.t - A.t));
      if (B.t - A.t < 0.06) top = f < 0.5 ? A : B;   // turning: the nearest
      else { under = B; f = Math.round(f * 50) / 50; }   // swaying: the two mixed
    }
    const w = A.c.width, h = A.c.height, c = LK.dyn('trophy:' + w + 'x' + h, w, h), g = c._g;
    const key = L.indexOf(top) + '|' + (under ? f : '-');
    if (c._key !== key) {
      c._key = key;
      g.setTransform(1, 0, 0, 1, 0, 0); g.globalCompositeOperation = 'source-over'; g.globalAlpha = 1;
      g.clearRect(0, 0, w, h);
      if (under) { g.drawImage(under.c, 0, 0); g.globalAlpha = 1 - f; }
      g.drawImage(top.c, 0, 0);
      g.globalAlpha = 1;
    }
    LK.put(c, Lmul(M, LT(A.x, A.y)), trA);
  }

  function popupLayers(m, T) {
    const K = KINDS[m.kind], tc = K.close;
    // ---- where things are, as the family's recording has them (measured frame by frame)
    // in: the crests come in at once, big (2.4 times) and low, touching, and shrink to their size as they rise (0.3 s)
    const big = Math.pow(1 - clamp(T / 0.3), 2.2);
    const sc = 1 + 1.43 * big;
    // then slide apart to the bar's ends, quick at first and easing in (0.47 s to 0.87 s)
    const openK = 1 - Math.pow(1 - clamp((T - 0.465) / 0.405), 2);
    // closing: back together in the middle, meeting in a flash of gold, then gone
    const closeK = eIn3(ramp(tc + 0.12, tc + 0.33, T));
    const spread = clamp(openK - closeK, 0, 1);
    // turned (yawAt): seen in perspective, so where they touch is each one's own reach towards the middle
    const yawL = yawAt(T, tc, -1), yawR = yawAt(T, tc, 1);
    const touch = R_CREST * sc * 0.985 * reach(yawL, 1);   // the home one's reach to the middle (the flash's height)
    const lx = lerp(960 - touch, OPEN_L, spread), rx = lerp(960 + R_CREST * sc * 0.985 * reach(yawR, -1), OPEN_R, spread);
    const cyM = lerp(930 + 95 * big, CY - 4, openK);
    const endK = ramp(tc + 0.36, tc + 0.5, T);
    const medScale = sc * lerp(1, 0.8, eIn3(endK));
    const medAlpha = ramp(0, 0.012, T) * (1 - endK);
    // ---- the trophy behind: up from below as they shrink, big and near, then standing back to its size behind the bar as
    // they open (its crown's top from 752 to 680), the white frame swinging round into place behind it
    const kind3 = m.trophy || MATCH.trophy || MATCH.comp;
    const back = eInOut3(ramp(0.45, 0.85, T));
    const tS = lerp(1.41, 0.75, back);
    const tY = lerp(752, 680, back) + (1 - eOut3(ramp(0.12, 0.3, T))) * 330 + eIn3(ramp(tc + 0.15, tc + 0.5, T)) * 320;
    const trA = ramp(0.12, 0.2, T) * (1 - ramp(tc + 0.3, tc + 0.5, T));
    const top0 = TROPHY_TOP0();
    const MT = LM(LT(960, tY), [tS, 0, 0, tS, 0, 0], LT(-960, -top0));
    const fIn = eOut3(ramp(0.2, 0.62, T)), fA = ramp(0.2, 0.3, T) * (1 - ramp(tc + 0.1, tc + 0.3, T)) * trA;
    const MF = LM(MT, LT(960 + (1 - fIn) * 240, 0), [Math.max(0.05, fIn), 0, 0, 1, 0, 0], LT(-960, 0));
    if (fA > 0.01 && SPR.frame) at(SPR.frame, MF, fA);
    if (trA > 0.01) {
      if (TSPR) trophyLayers(T, trA, MT);
      else at(SPR.tr2d, MT, trA);
      // glints on the trophy's top and shoulders, following its size and its top
      const gl = [[-62, 18, 1.2], [0, 4, 2.4], [62, 18, 3.6], [-48, 140, 5.0], [55, 175, 0.6]];
      const gf = T3_FIT[kind3] || T3_FIT.generic, gs = sparkleBake(26 * Math.max(0.7, gf[2]));
      for (const [x, y, ph] of gl) {
        const a = Math.pow(Math.max(0, Math.sin(T * 2.1 + ph * 1.7)), 14) * 0.9 * trA;
        if (a > 0.01) at(gs, LM(MT, LT(960 + x * gf[2], top0 + gf[3] + y * gf[2]), [1 / tS, 0, 0, 1 / tS, 0, 0]), a, 'lighter');
      }
    }
    // the lights: gold where the crests meet as they come in; a cool light on the frame's top corner as it swings round
    const fl0 = 1 - ramp(0.03, 0.3, T);
    if (fl0 > 0.01) at(flareBake(150, true)[0], [sc * 0.85, 0, 0, sc * 0.85, 960, cyM - touch * 0.78], 0.95 * fl0, 'lighter');
    const cornerA = Math.sin(PI * ramp(0.24, 0.86, T)) * trA;
    if (cornerA > 0.01) {
      const fw = 265 / 0.75, ft = top0 + 92 / 0.75;
      const cx0 = 960 + (1 - fIn) * 240 + Math.max(0.05, fIn) * (-fw / 2);
      const P = [MT[0] * cx0 + MT[2] * ft + MT[4], MT[1] * cx0 + MT[3] * ft + MT[5]];
      at(flareBake(120, false)[0], LT(P[0], P[1]), 0.85 * cornerA, 'lighter');
      at(flareBake(120, false)[2], [1, 0, 0, 0.45, P[0], P[1]], 0.6 * cornerA, 'lighter');
    }
    // ---- what the tab and the bar say now
    let page = 0, flipK = -1, swapK = -1;
    K.steps.forEach(([ts, ty], i) => {
      const dur = ty === 'flip' ? 0.4 : 0.42;
      if (T >= ts + dur) page = i + 1;
      else if (T >= ts) { page = i; if (ty === 'flip') flipK = (T - ts) / dur; else swapK = (T - ts) / dur; }
    });
    const last = K.pages.length - 1;
    const cur = Math.min(flipK >= 0.5 ? page + 1 : page, last);
    const [tabKind, mainKind] = K.pages[cur];
    // the flip turns the bar (and its tab) over about its middle line
    let sy = 1, skew = 0, shade = 0;
    if (flipK >= 0) { sy = Math.abs(Math.cos(PI * flipK)); skew = -0.32 * Math.sin(PI * flipK); shade = Math.sin(PI * flipK); }
    const tabOpen = eOut3(ramp(0.56, 0.68, T));
    const tabGone = ramp(tc, tc + 0.15, T);
    const syc = Math.max(0.02, sy), G = [1, 0, 0, syc, 0, CY - CY * syc];
    // the tab (behind the bar, which hides its foot): on a change its words go, a light sweeps across, the new words come
    // in out of a blur
    let tw = TABW[tabKind], newKind = null;
    if (swapK >= 0) { newKind = K.pages[Math.min(page + 1, last)][0]; tw = lerp(TABW[tabKind], TABW[newKind], eInOut3(clamp((swapK - 0.25) / 0.5))); }
    const bx0 = Math.max(BAR_L, lx + R_CREST * 0.35 * medScale), bx1 = Math.min(BAR_R, rx - R_CREST * 0.35 * medScale);
    if (tabGone < 1 && tabOpen > 0.01) {
      const rr = 1;
      const half = (tw / 2 + 24) * tabOpen, cx0 = Math.max(bx0, 960 - half), cx1 = Math.min(bx1, 960 + half);
      if (cx1 - cx0 > 2) {
        const top = CY - BAR_H / 2 - TAB_H, MG = G;
        LK.clip('tab', Lmul(G, LT(cx0, top - 40)), cx1 - cx0, TAB_H + 40);
        tabLayers(G, tw, rr);
        if (swapK >= 0) {
          if (swapK < 0.38) { const a = 1 - swapK / 0.38; if (a > 0.01) at(tabContentBake(tabKind, m, 0), MG, a); }
          else { const k2 = (swapK - 0.38) / 0.62; if (k2 > 0.01) at(tabContentBake(newKind, m, blurLvl(8 * (1 - k2))), MG, k2); }
          tabSweep(G, tw, top, swapK);
        } else if (1 - tabGone > 0.01) at(tabContentBake(tabKind, m, blurLvl(6 * tabGone)), MG, 1 - tabGone);
        LK.endClip();
      }
    }
    // the bar between the crests, opening out: its words, a shade as it flips, a sheen along it as it opens
    const barA = clamp(spread * 6) * (1 - endK);
    if (bx1 - bx0 >= 2 && barA > 0.002) {
      LK.clip('bar', Lmul(G, LT(bx0, CY - BAR_H / 2 - 2)), bx1 - bx0, BAR_H + 4);
      at(SPR.bar, G, barA);
      if (bx1 - bx0 > 4 && barA > 0.01) {
        const ta = (1 - ramp(tc + 0.08, tc + 0.24, T)) * barA;
        at(barTextBake(mainKind, m), Lmul(G, [1, 0, skew, 1, -skew * CY, 0]), ta);
        if (shade > 0) LK.put(LK.fill('rgb(0,0,20)'), Lmul(G, LK.rect(BAR_L, CY - BAR_H / 2, BAR_R - BAR_L, BAR_H, 4, 4)), ta * 0.45 * shade);
        const sw = ramp(0.86, 1.3, T);
        if (sw > 0 && sw < 1) at(SPR.sheen, Lmul(G, LT(lerp(bx0 - 200, bx1 + 200, sw), 0)), ta, 'lighter');
      }
      LK.endClip();
    }
    // the V (or score) between the crests
    const vIn = eOutBack(ramp(0.44, 0.56, T), 1.6) * (1 - ramp(tc + 0.05, tc + 0.2, T));
    if (vIn > 0.01 && (mainKind === 'vs' || mainKind === 'score')) at(centreBake(mainKind, m), Lmul(G, [vIn, 0, 0, vIn, 960 - 960 * vIn, CY - CY * vIn]), 1);
    // the crests, in front, turned as the recording's (yawAt)
    const glow = 0.3 + 0.5 * Math.sin(PI * ramp(0.0, 0.6, T)) + 0.6 * Math.sin(PI * ramp(tc + 0.15, tc + 0.6, T));
    const sheenL = ramp(1.35, 2.1, T) + ramp(5.0, 5.75, T), sheenR = ramp(1.5, 2.25, T) + ramp(5.15, 5.9, T);
    medalLayers('home', lx, cyM, medScale, medAlpha, sheenL % 1 === 0 ? 0 : sheenL % 1, yawL, Math.min(1.2, glow));
    medalLayers('away', rx, cyM, medScale, medAlpha, sheenR % 1 === 0 ? 0 : sheenR % 1, yawR, Math.min(1.2, glow));
    // where they meet as it closes: the gold flash
    const meet = Math.sin(PI * ramp(tc + 0.26, tc + 0.54, T));
    if (meet > 0.01) {
      at(flareBake(150, true)[0], [1.5, 0, 0, 1.5, 960, CY - 40], 0.95 * meet, 'lighter');
      flareL(960, CY - 60, 90, 0.75 * meet);
    }
  }

  // ---- a goal, quick ('tick'): its parts, drawn once
  // a critically damped spring from 0 to 1 over its span: settled with no overshoot (as the native pop-up's)
  const SPRING_W = 9.2, SPRING_END = 1 - (1 + SPRING_W) * Math.exp(-SPRING_W);
  const spring = (k) => (k >= 1 ? 1 : k <= 0 ? 0 : (1 - (1 + SPRING_W * k) * Math.exp(-SPRING_W * k)) / SPRING_END);
  const SCORE_F = 60, SCORE_LS = 2;
  // where the score's parts stand: the dash in the middle of the box, each side's number against it
  function scoreGeom(g) {
    fontBC(g, 700, SCORE_F, SCORE_LS);
    const wd = g.measureText('-').width - SCORE_LS;
    return { wd, base: CY + capOf(SCORE_F) / 2 + 0.5 };
  }
  // one side's number (or the dash: which 0), dark on the box's white, a sprite the size of the box
  function digitBake(which, n) {
    const key = 'dg:' + which + ':' + n;
    return SPR[key] || (SPR[key] = bake(960 - 70, CY - 50, 140, 100, (g) => {
      const G = scoreGeom(g);
      fontBC(g, 700, SCORE_F, SCORE_LS); g.textBaseline = 'alphabetic'; g.fillStyle = '#0b1d4d';
      if (which === 0) { g.textAlign = 'center'; g.fillText('-', 960 + SCORE_LS / 2, G.base); }
      else if (which === 1) { g.textAlign = 'right'; g.fillText(String(n), 960 - G.wd / 2 - 1, G.base); }
      else { g.textAlign = 'left'; g.fillText(String(n), 960 + G.wd / 2 + 1 + SCORE_LS, G.base); }
    }));
  }
  // the scorers' kit colour over the box, with its glow round it
  function flashBake(col) {
    return SPR.flash || (SPR.flash = bake(960 - 62 - 40, CY - 45 - 40, 124 + 80, 90 + 80, (g) => {
      g.shadowColor = col; g.shadowBlur = 26;
      g.beginPath(); g.roundRect(960 - 62, CY - 46, 124, 92, 5); g.fillStyle = col; g.fill();
    }));
  }
  // the trophy standing behind the bar, still: one turn of the 3D model (or the drawing), cut to its pixels
  function trophyStill(kind3) {
    const T3 = window.TROPHY3D, fit = T3_FIT[kind3] || T3_FIT.generic, t0 = performance.now();
    const cv = T3.render(kind3, 0.04, 0, 1.0);
    const k = (T3_H * fit[0]) / (cv.height * 0.9), dw = Math.ceil(cv.width * k), dh = Math.ceil(cv.height * k);
    const X0 = 960 - dw / 2, Y0 = T_TOP - cv.height * 0.08 * k + fit[1];
    const full = mk(dw, dh), fg = full.getContext('2d', { willReadFrequently: true });
    fg.imageSmoothingQuality = 'high'; fg.drawImage(cv, 0, 0, dw, dh);
    const d = fg.getImageData(0, 0, dw, dh).data;
    let x0 = dw, y0 = dh, x1 = -1, y1 = -1;
    for (let y = 0; y < dh; y += 2) for (let x = 0; x < dw; x += 2) if (d[(y * dw + x) * 4 + 3] > 1) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; }
    if (x1 < 0) { x0 = 0; y0 = 0; x1 = dw - 1; y1 = dh - 1; }
    x0 = Math.max(0, x0 - 4); y0 = Math.max(0, y0 - 4); x1 = Math.min(dw - 1, x1 + 4); y1 = Math.min(dh - 1, y1 + 4);
    const c = mk(x1 - x0 + 1, y1 - y0 + 1); c.getContext('2d').drawImage(full, -x0, -y0);
    SPR.trStill = { c, x: Math.floor(X0) + x0, y: Math.floor(Y0) + y0 };
    if (window.BX) BX.log('trophy: one turn of ' + c.width + 'x' + c.height + ' drawn in ' + (performance.now() - t0).toFixed(0) + ' ms');
  }
  function bakeGoal(m) {
    const g0 = mk(8, 8).getContext('2d');
    const tab = m.scorer ? 'goalscorer' : null;
    if (tab) { TABW[tab] = tabWidth(tabItems(g0, tab, m)); tabContentBake(tab, m, 0); }
    barTextBake('score', m);
    SPR.box = bake(960 - 62 - 24, CY - 45 - 24, 124 + 48, 90 + 48, (g) => centreBox(g, 'score', m, CY, 1, true));
    const side = m.side === 2 ? 'away' : 'home';
    flashBake(TEAMS[side] ? TEAMS[side].c1 : '#ffffff');
    for (const n of new Set([m.prev[0], m.prev[1], m.score[0], m.score[1]])) { digitBake(1, n); digitBake(2, n); }
    digitBake(0, 0);
  }

  function goalLayers(m, T) {
    const light = !!m.light, D = light ? GT.LIGHT : 1, C = GT.CLOSE;
    // closing back to the middle, only when the app does not take the bar (no hand-back)
    const closeK = eIn3(ramp(C, C + 0.25, T)), endK = ramp(C + 0.3, C + 0.45, T);
    // the crests: from a touch bigger at the middle, touching, out to the bar's ends (FastOutSlowIn-like ease out)
    const openK = eOut3(ramp(GT.OPEN0, GT.OPEN1, T));
    const spread = clamp(openK - closeK);
    const sc = (1 + 0.18 * D * (1 - openK)) * lerp(1, 0.8, eIn3(endK));
    const touch = R_CREST * sc * 0.985;
    const lx = OPEN_L + (960 - touch - OPEN_L) * D * (1 - spread), rx = OPEN_R - (OPEN_R - 960 - touch) * D * (1 - spread);
    const cyM = CY - 4;
    const medA = ramp(0, 0.08, T) * (1 - endK);
    // the trophy behind: up from behind the bar as it opens, standing; back down behind it before the hand-back
    const kind3 = m.trophy || MATCH.trophy || MATCH.comp;
    const trA = ramp(GT.TROPHY0, GT.TROPHY0 + 0.14, T) * (1 - ramp(GT.TROPHY_BACK0 + 0.08, GT.TROPHY_BACK1, T));
    const tY = 680 + (1 - eOut3(ramp(GT.TROPHY0, GT.TROPHY1, T))) * 200 * D + eIn3(ramp(GT.TROPHY_BACK0, GT.TROPHY_BACK1, T)) * 220 * D;
    const top0 = TROPHY_TOP0(), tS = 0.75;
    const MT = LM(LT(960, tY), [tS, 0, 0, tS, 0, 0], LT(-960, -top0));
    if (trA > 0.01) {
      if (SPR.frame) at(SPR.frame, MT, trA);
      at(SPR.trStill || SPR.tr2d, MT, trA);
      if (!light) {
        const gl = [[-62, 18, 1.2], [0, 4, 2.4], [62, 18, 3.6], [-48, 140, 5.0], [55, 175, 0.6]];
        const gf = T3_FIT[kind3] || T3_FIT.generic, gs = sparkleBake(26 * Math.max(0.7, gf[2]));
        for (const [x, y, ph] of gl) {
          const a = Math.pow(Math.max(0, Math.sin(T * 2.1 + ph * 1.7)), 14) * 0.9 * trA;
          if (a > 0.01) at(gs, LM(MT, LT(960 + x * gf[2], top0 + gf[3] + y * gf[2]), [1 / tS, 0, 0, 1 / tS, 0, 0]), a, 'lighter');
        }
      }
    }
    const bx0 = Math.max(BAR_L, lx + R_CREST * 0.35 * sc), bx1 = Math.min(BAR_R, rx - R_CREST * 0.35 * sc);
    // the tab with the scorer: widening from the middle and rising from behind the bar, up three seconds, then back down
    const tab = m.scorer ? 'goalscorer' : null;
    if (tab) {
      const upK = eOut3(ramp(GT.TAB0, GT.TAB1, T)), downK = eIn3(ramp(GT.TAB_BACK0, GT.TAB_BACK1, T));
      const rise = (1 - (1 - upK) * D) * (1 - downK);
      const widen = 1 - (1 - eOut3(ramp(GT.TAB0, GT.TAB0 + 0.22, T))) * D;
      const shown = ramp(GT.TAB0, GT.TAB0 + 0.06, T) * (1 - ramp(GT.TAB_BACK1 - 0.04, GT.TAB_BACK1, T));
      const tw = TABW[tab], half = (tw / 2 + 24) * widen, cx0 = Math.max(bx0, 960 - half), cx1 = Math.min(bx1, 960 + half);
      if (shown > 0.01 && cx1 - cx0 > 2) {
        const top = CY - BAR_H / 2 - TAB_H, G = LT(0, 0);
        LK.clip('tab', LT(cx0, top - 40), cx1 - cx0, TAB_H + 40);
        const M = LT(0, (1 - rise) * TAB_H);
        tabLayers(G, tw, rise);
        const wa = ramp(GT.WORDS0, GT.WORDS1, T) * (1 - ramp(GT.TAB_BACK0, GT.TAB_BACK0 + 0.14, T));
        if (wa > 0.01) at(tabContentBake(tab, m, 0), M, wa);
        LK.endClip();
      }
    }
    // the bar between the crests, the names on it, a sheen along it as it opens
    const barA = ramp(GT.BAR0, GT.BAR1, T) * (1 - endK);
    if (bx1 - bx0 >= 2 && barA > 0.002) {
      LK.clip('bar', LT(bx0, CY - BAR_H / 2 - 2), bx1 - bx0, BAR_H + 4);
      at(SPR.bar, LT(0, 0), barA);
      const ta = ramp(GT.NAMES0, GT.NAMES1, T) * (1 - ramp(C + 0.04, C + 0.2, T)) * barA;
      if (ta > 0.01) at(barTextBake('score', m), LT(0, 0), ta);
      const sw = ramp(0.4, 0.85, T);
      if (!light && sw > 0 && sw < 1) at(SPR.sheen, LT(lerp(bx0 - 200, bx1 + 200, sw), 0), ta, 'lighter');
      LK.endClip();
    }
    // the score box: in with a small overshoot (lighter: from most of its size), its bump as the number ticks
    const boxK = ramp(GT.BOX0, GT.BOX1, T);
    const vIn = (1 - (1 - eOutBack(boxK, 1.6)) * D) * (1 - eIn3(ramp(C + 0.05, C + 0.2, T)));
    const boxA = ramp(GT.BOX0, GT.BOX0 + 0.06, T);
    const bump = GT.BUMP0 <= T && T <= GT.BUMP1
      ? (T < GT.BUMP_PEAK ? eOut3(ramp(GT.BUMP0, GT.BUMP_PEAK, T)) : 1 - spring(ramp(GT.BUMP_PEAK, GT.BUMP1, T))) : 0;
    const ticks = m.side === 1 || m.side === 2;
    const bs = vIn * (1 + (GT.BUMP - 1) * D * (ticks ? bump : 0));
    if (bs > 0.01 && boxA > 0.01) {
      const MB = [bs, 0, 0, bs, 960 - 960 * bs, CY - CY * bs];
      at(SPR.box, MB, boxA);
      const flashA = !light && ticks ? (T < GT.FLASH_PEAK ? ramp(GT.FLASH0, GT.FLASH_PEAK, T) : 1 - ramp(GT.FLASH_PEAK, GT.FLASH1, T)) : 0;
      if (flashA > 0.01) at(SPR.flash, MB, 0.6 * flashA);
      // the numbers, inside the box: the scoring side's old one up and out, the new one up from below
      LK.clip('score', Lmul(MB, LT(960 - 62, CY - 45)), 124, 90);
      const sideN = (s, n) => at(digitBake(s, n), MB, boxA);
      at(digitBake(0, 0), MB, boxA);
      for (const s of [1, 2]) {
        const was = m.prev[s - 1], now = m.score[s - 1];
        if (!ticks || s !== m.side || was === now) { sideN(s, T < GT.TICK_IN0 ? was : now); continue; }
        const outK = ramp(GT.TICK_OUT0, GT.TICK_OUT1, T), inK = ramp(GT.TICK_IN0, GT.TICK_IN1, T);
        if (outK < 1) at(digitBake(s, was), Lmul(MB, LT(0, -eIn3(outK) * GT.DIGIT_DY * D)), boxA * (1 - outK));
        if (inK > 0) at(digitBake(s, now), Lmul(MB, LT(0, (1 - spring(inK)) * GT.DIGIT_DY * D)), boxA * ramp(0, 0.25, inK));
      }
      LK.endClip();
    }
    // the crests, in front, face on, their blue light steady (drawn once)
    medalLayers('home', lx, cyM, sc, medA, 0, 0, 0.3);
    medalLayers('away', rx, cyM, sc, medA, 0, 0, 0.3);
    const meet = light ? 0 : Math.sin(PI * ramp(C + 0.22, C + 0.5, T));
    if (meet > 0.01) at(flareBake(150, true)[0], [1.5, 0, 0, 1.5, 960, CY - 40], 0.8 * meet, 'lighter');
  }

  // ---------------------------------------------------------------- the frame: the layers placed for second t
  function drawFrame(t) {
    LK.begin();
    for (const m of POP.moments) {
      const T = t - m.t0;
      if (T >= -0.001 && T <= popLen(m)) {
        if (m.kind === 'tick') goalLayers(m, T);
        else popupLayers(m, warp(m.kind, T));
      }
    }
    LK.end();
  }

  function grade(g) {
    if (CFG.grade === 'night') { g.fillStyle = 'rgba(20,40,70,0.07)'; g.globalCompositeOperation = 'screen'; g.fillRect(0, 0, W, H); g.globalCompositeOperation = 'source-over'; }
  }

  async function init() {
    const t0 = performance.now();
    for (const w of [500, 600, 700, 800]) await document.fonts.load(`${w} 40px Outfit`);
    for (const w of [600, 700, 800]) await document.fonts.load(`${w} 40px 'Barlow Condensed'`);
    for (const w of [600, 700]) await document.fonts.load(`${w} 40px 'KhandM'`, 'AZaz09&ØÖÉ');
    await document.fonts.load('700 30px BarlowSC', 'AZaz09');   // the competition's pill
    await document.fonts.ready;
    const A = window.ASSET_URLS || {};
    // a crest or logo that will not come is left out (a plain coin, no logo) rather than stopping the pop-up
    const img = async (url) => { if (!url) return null; try { const im = new Image(); im.src = url; await im.decode(); return im; } catch (e) { return null; } };
    for (const side of ['home', 'away']) { const im = await img(A[side]); if (im) IMG[side] = im; }
    for (const [k, url] of Object.entries(A.logos || {})) { const im = await img(url); if (im) LOGO[k] = im; }
    if (A.mark) { const im = await img(A.mark); if (im) LOGO.mark = im; }   // the competition's own: its logo, then its name
    if (A.photo) { const im = await img(A.photo); if (im) IMG.photo = im; }   // a quick goal's scorer (else his crest)
    if (POP.background !== 'none') { GL = groundLight(); buildCrowd(); buildSky(); }   // the live overlay draws no ground
    window.RIBBON_COLORS = [TEAMS.home.c1, TEAMS.away.c1];
    for (let i = 0; i < 50 && !window.TROPHY3D_READY; i++) await new Promise((r) => setTimeout(r, 100));
    if (!window.TROPHY3D) for (const k of Object.keys(TROPHY_DRAW)) trophyCanvas(k);
    medallion('home'); medallion('away');
    // every part drawn now, once (the frames only place them): the fixed parts, each moment's words, the trophy turned
    LK.mount();
    bakeFixed();
    const Q = POP.q || {};
    // a goal with no scorer given: its score under the competition alone
    for (const m of POP.moments) if (m.kind === 'restart' && !m.scorer) m.kind = 'goal';
    for (const m of POP.moments) {
      const kind3 = m.trophy || MATCH.trophy || MATCH.comp;
      if (m.kind === 'tick') {
        // a quick goal: its own parts, the trophy one still turn (no turning in or away)
        bakeGoal(m);
        if (window.TROPHY3D) trophyStill(kind3);
        else { const c = trophyCanvas(kind3); SPR.tr2d = { c, x: 960 - c.width / 2, y: T_TOP - 10 }; }
        continue;
      }
      bakeMoment(m);
      if (window.TROPHY3D) {
        if (+Q.t3res > 0 && +Q.t3res < 1 && window.TROPHY3D.setRes) window.TROPHY3D.setRes(+Q.t3res);
        await trophySprites(kind3, KINDS[m.kind].close);
      } else {
        const c = trophyCanvas(kind3);
        SPR.tr2d = { c, x: 960 - c.width / 2, y: T_TOP - 10 };
      }
    }
    // every part's drawing done now, on this TV's GPU: its WebView keeps a canvas's drawing until something reads it, so
    // the Streamer's PowerVR did it all in the first frames seen (one to two seconds each). Each is read once, small,
    // into a scratch canvas, and one read back of that waits for the lot.
    const s0 = performance.now(), scratch = mk(4, 4).getContext('2d', { willReadFrequently: false });
    let touched = 0;
    const touch = (c) => { if (c && c.width > 1 && c.height > 1) { scratch.drawImage(c, 0, 0, 4, 4); touched++; } };
    for (const v of Object.values(SPR)) (Array.isArray(v) ? v : [v]).forEach((s) => touch(s && s.c));
    if (TSPR) TSPR.list.forEach((s) => touch(s.c));
    scratch.getImageData(0, 0, 1, 1);
    if (window.BX) BX.log('settled ' + touched + ' parts in ' + (performance.now() - s0).toFixed(0) + ' ms');
    window.DUR = POP.dur;
    window.SOL = SOL;
    window.INIT_MS = performance.now() - t0;
    window.drawFrame = drawFrame;
    window.READY = true;
    if (window.onBroadcastReady) window.onBroadcastReady();
  }
  init().catch((e) => { window.INIT_ERR = String(e && e.stack || e); if (window.onBroadcastFailed) window.onBroadcastFailed(window.INIT_ERR); });
})();
