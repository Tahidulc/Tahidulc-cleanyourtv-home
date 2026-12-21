/**
 * A made-up IPTV provider on 127.0.0.1 for the tests and the screenshot script: an M3U, an Xtream player API (user
 * "demo", password "demo-pass"), a gzip'd XMLTV guide around the current time (each programme with a made-up
 * landscape, /art/), MPEG-TS bytes, an HLS playlist, a redirect and a file that answers Range. Nothing here is a real
 * service or login.
 *
 * With `live: true`, what Live TV's own features need too: a channel in three qualities (Arena Sport 1 FHD and SD),
 * catch-up (M3U catchup-source and Xtream tv_archive, with /archive/ and /timeshift/ answering), a guide that goes back
 * a day with programme pictures (<icon>, every other one: /pic/), a second playlist (/list2.m3u, one channel a copy of World Report), Xtream's
 * get_short_epg, and a stand-in for TVMaze under /tvmaze/.
 */

import fs from "node:fs";
import http from "node:http";
import type { AddressInfo } from "node:net";
import zlib from "node:zlib";

export const USER = "demo";
export const PASS = "demo-pass";

const CHANNELS = [
  { id: 1, name: "Homefield News", group: "News", tvg: "news.hf", colour: "#d94841" },
  { id: 2, name: "World Report", group: "News", tvg: "world.hf", colour: "#3a7bd5" },
  { id: 3, name: "Arena Sport 1", group: "Sport", tvg: "arena1.hf", colour: "#2fa36b" },
  { id: 4, name: "Arena Sport 2", group: "Sport", tvg: "arena2.hf", colour: "#e0a030" },
  { id: 5, name: "Kick Off TV", group: "Sport", tvg: "kickoff.hf", colour: "#8e5bd0" },
  { id: 6, name: "Cinema Classics", group: "Movies", tvg: "cinema.hf", colour: "#c0507a" },
  { id: 7, name: "Family Movies", group: "Movies", tvg: "family.hf", colour: "#4aa8b8" },
  { id: 8, name: "Nature Planet", group: "Documentary", tvg: "nature.hf", colour: "#5d9c3b" },
  { id: 9, name: "History Lane", group: "Documentary", tvg: "history.hf", colour: "#a0703c" },
  { id: 10, name: "Kids Corner", group: "Kids", tvg: "kids.hf", colour: "#f06292" },
  { id: 11, name: "Music Hits", group: "Music", tvg: "music.hf", colour: "#26a69a" },
  { id: 12, name: "Local Weather", group: "News", tvg: "", colour: "#78909c" },
];

const TITLES: Record<string, string[]> = {
  News: ["Morning Headlines", "The Briefing", "World at One", "Business Today", "Evening News", "Late Edition"],
  Sport: ["Matchday Live", "Cup Highlights", "Racing Weekend", "The Pundits", "Golf Round-Up", "Football Tonight"],
  Movies: ["The Long Road", "Midnight Express Train", "Summer of Stars", "The Quiet Harbour", "Double Feature"],
  Documentary: ["Wild Coasts", "Ancient Cities", "The Deep", "Mountains", "Inventions That Changed Us"],
  Kids: ["Cartoon Club", "Little Explorers", "Puzzle Time", "Story Hour"],
  Music: ["Top 40", "Acoustic Sessions", "Throwback Hits", "Live Lounge"],
};

function logo(c: (typeof CHANNELS)[number]): string {
  const initials = c.name
    .split(" ")
    .map((w) => w[0])
    .join("")
    .slice(0, 3);
  return `<svg xmlns="http://www.w3.org/2000/svg" width="160" height="90"><rect rx="12" width="160" height="90" fill="${c.colour}"/><text x="80" y="58" font-family="Arial" font-weight="bold" font-size="34" fill="#fff" text-anchor="middle">${initials}</text></svg>`;
}

function stamp(ms: number): string {
  const d = new Date(ms);
  const p = (n: number) => String(n).padStart(2, "0");
  return `${d.getUTCFullYear()}${p(d.getUTCMonth() + 1)}${p(d.getUTCDate())}${p(d.getUTCHours())}${p(d.getUTCMinutes())}00 +0000`;
}

/** A made-up programme picture (a landscape in the group's colours), for the guide's <icon> and Home's cards. */
function art(group: string, n: number): string {
  const hues: Record<string, number> = { News: 210, Sport: 140, Movies: 330, Documentary: 95, Kids: 45, Music: 175 };
  const h = ((hues[group] ?? 260) + n * 23) % 360;
  const sun = 260 + ((n * 211) % 760);
  return `<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="720" viewBox="0 0 1280 720"><defs><linearGradient id="s" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="hsl(${h},55%,22%)"/><stop offset="1" stop-color="hsl(${(h + 40) % 360},70%,58%)"/></linearGradient></defs><rect width="1280" height="720" fill="url(#s)"/><circle cx="${sun}" cy="300" r="${90 + (n % 3) * 30}" fill="hsl(${(h + 180) % 360},90%,75%)" opacity=".85"/><path d="M0 520 Q320 ${400 + (n % 4) * 30} 640 500 T1280 470 V720 H0Z" fill="hsl(${h},45%,16%)"/><path d="M0 600 Q400 540 820 610 T1280 590 V720 H0Z" fill="hsl(${h},40%,9%)"/></svg>`;
}

/** Live mode's extra channels: Arena Sport 1's other qualities (the same guide id), in its category. */
const VERSIONS = [
  { id: 31, name: "Arena Sport 1 FHD", group: "Sport", tvg: "arena1.hf", colour: "#2fa36b" },
  { id: 32, name: "Arena Sport 1 SD", group: "Sport", tvg: "arena1.hf", colour: "#2fa36b" },
];
/** Live mode: the channels whose provider keeps an archive (three days). */
const ARCHIVED = new Set([1, 3, 6, 9, 31]);

export function guideXml(now: number, o: { live?: boolean; base?: string } = {}): string {
  const back = o.live ? 26 * 3600_000 : 2 * 3600_000;
  const start = Math.floor(now / 1800_000) * 1800_000 - back;
  const out = [`<?xml version="1.0" encoding="UTF-8"?>`, `<tv generator-info-name="fake">`];
  for (const c of CHANNELS) {
    const icon = o.live && c.id === 12 && o.base ? `<icon src="${o.base}/logo/${c.id}.svg"/>` : "";
    out.push(`<channel id="${c.tvg || "weather.hf"}"><display-name>${c.name}</display-name>${icon}</channel>`);
  }
  CHANNELS.forEach((c, ci) => {
    const titles = TITLES[c.group];
    let t = start - (ci % 3) * 15 * 60_000;
    let i = ci;
    while (t < now + 14 * 3600_000) {
      const len = [30, 60, 90, 45, 120][(i + ci) % 5] * 60_000;
      const title = titles[i % titles.length];
      // Live mode: every other programme has the guide's own picture; the rest are found by title (/tvmaze/).
      // Otherwise each has a landscape (/art/: Home's spotlight and cards).
      const icon = !o.base
        ? ""
        : o.live
          ? i % 2 === 0 ? `<icon src="${o.base}/pic/${encodeURIComponent(title)}.svg"/>` : ""
          : `<icon src="${o.base}/art/${c.group}/${i % titles.length}.svg"/>`;
      out.push(
        `<programme start="${stamp(t)}" stop="${stamp(t + len)}" channel="${c.tvg || "weather.hf"}"><title>${title}</title><desc>${title} on ${c.name}: a made-up programme for testing Homefield's guide, with a description long enough to fill two lines of the info banner.</desc><category>${c.group}</category>${icon}</programme>`,
      );
      t += len;
      i++;
    }
  });
  out.push("</tv>");
  return out.join("\n");
}

/** 188-byte TS packets of nothing (sync byte 0x47, null PID), enough for the proxy to pass on. */
function tsBytes(packets: number): Buffer {
  const b = Buffer.alloc(188 * packets, 0xff);
  for (let i = 0; i < packets; i++) {
    b[i * 188] = 0x47;
    b[i * 188 + 1] = 0x1f;
    b[i * 188 + 2] = 0xff;
    b[i * 188 + 3] = 0x10;
  }
  return b;
}

export interface FakeProvider {
  base: string;
  close(): Promise<void>;
  requests: Array<{ url: string; headers: http.IncomingHttpHeaders }>;
}

/** A programme's picture: its title on a coloured ground (what a guide's <icon> or TVMaze would give). */
function picture(title: string, hue: number): string {
  const words = title.replace(/[<&>"]/g, "");
  return `<svg xmlns="http://www.w3.org/2000/svg" width="640" height="360"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="hsl(${hue},70%,45%)"/><stop offset="1" stop-color="hsl(${(hue + 50) % 360},70%,22%)"/></linearGradient></defs><rect width="640" height="360" fill="url(#g)"/><circle cx="520" cy="90" r="120" fill="rgba(255,255,255,0.12)"/><text x="40" y="300" font-family="Arial" font-weight="bold" font-size="44" fill="#fff">${words}</text></svg>`;
}

function hueOf(s: string): number {
  let h = 0;
  for (const ch of s) h = (h * 31 + ch.charCodeAt(0)) % 360;
  return h;
}

/**
 * tsFile: a real MPEG-TS clip to serve for the live channels (the screenshot script makes one with ffmpeg).
 * live: Live TV's extras (see the top of this file). tsRate: the clip served at about this many bytes a second
 * (as a live stream comes), rather than at once.
 */
export function startFakeProvider(now = Date.now(), o: { tsFile?: string; live?: boolean; tsRate?: number } = {}): Promise<FakeProvider> {
  const requests: FakeProvider["requests"] = [];
  const server = http.createServer((req, res) => {
    requests.push({ url: req.url ?? "", headers: req.headers });
    const u = new URL(req.url ?? "/", "http://x");
    const base = `http://${req.headers.host}`;
    const p = u.pathname;
    const sendTs = () => {
      res.writeHead(200, { "content-type": "video/mp2t" });
      if (!o.tsFile) return void res.end(tsBytes(20));
      if (!o.tsRate) return void fs.createReadStream(o.tsFile).pipe(res);
      // As a live stream comes: a slice every 200 ms.
      const data = fs.readFileSync(o.tsFile);
      const step = Math.max(188, Math.floor(o.tsRate / 5 / 188) * 188);
      let at = 0;
      const t = setInterval(() => {
        if (res.destroyed || at >= data.length) {
          clearInterval(t);
          return void res.end();
        }
        res.write(data.subarray(at, at + step));
        at += step;
      }, 200);
      res.on("close", () => clearInterval(t));
    };
    if (p === "/list.m3u") {
      const lines = [`#EXTM3U url-tvg="${base}/guide.xml.gz"`];
      const all = o.live ? [...CHANNELS.slice(0, 3), ...VERSIONS, ...CHANNELS.slice(3)] : CHANNELS;
      all.forEach((c, i) => {
        const archive = o.live && ARCHIVED.has(c.id) ? ` catchup="default" catchup-days="3" catchup-source="${base}/archive/${c.id}.ts?utc={utc}&end={utcend}"` : "";
        const logo = o.live && c.id === 12 ? "" : `${base}/logo/${c.id}.svg`;
        lines.push(`#EXTINF:-1 tvg-id="${c.tvg}" tvg-logo="${logo}" group-title="${c.group}" tvg-chno="${i + 1}"${archive},${c.name}`);
        lines.push(c.id === 2 ? `${base}/hls/${c.id}/index.m3u8` : `${base}/live/${c.id}.ts`);
      });
      lines.push(`#EXTINF:-1 tvg-type="movie" group-title="Films",A Film`, `${base}/movie/x/y/1.mp4`);
      res.writeHead(200, { "content-type": "audio/x-mpegurl" }).end(lines.join("\n"));
    } else if (p === "/list2.m3u") {
      // A second playlist: a copy of World Report (the same guide id) and a channel of its own.
      res.writeHead(200, { "content-type": "audio/x-mpegurl" }).end(
        [
          `#EXTM3U`,
          `#EXTINF:-1 tvg-id="world.hf" group-title="News",World Report`,
          `${base}/live/2.ts`,
          `#EXTINF:-1 tvg-id="" group-title="Extra",Second Playlist Channel`,
          `${base}/live/41.ts`,
        ].join("\n"),
      );
    } else if (p === "/guide.xml.gz") {
      res.writeHead(200, { "content-type": "application/gzip" }).end(zlib.gzipSync(guideXml(now, { live: o.live, base })));
    } else if (p === "/guide.xml") {
      res.writeHead(200, { "content-type": "text/xml" }).end(guideXml(now, { live: o.live, base }));
    } else if (p.startsWith("/art/")) {
      const m = /^\/art\/(\w+)\/(\d+)\.svg$/.exec(p);
      if (!m) return void res.writeHead(404).end();
      res.writeHead(200, { "content-type": "image/svg+xml" }).end(art(m[1], Number(m[2])));
    } else if (p.startsWith("/pic/")) {
      const title = decodeURIComponent(p.slice(5).replace(/\.svg$/, ""));
      res.writeHead(200, { "content-type": "image/svg+xml" }).end(picture(title, hueOf(title)));
    } else if (p === "/tvmaze/singlesearch/shows") {
      const q = u.searchParams.get("q") ?? "";
      if (!q || q.includes("nothing")) return void res.writeHead(404, { "content-type": "application/json" }).end("{}");
      res.writeHead(200, { "content-type": "application/json" }).end(JSON.stringify({ name: q, image: { original: `${base}/pic/${encodeURIComponent("Show " + q)}.svg` } }));
    } else if (p === "/tvmaze/search/shows") {
      const q = u.searchParams.get("q") ?? "";
      res.writeHead(200, { "content-type": "application/json" }).end(
        JSON.stringify([1, 2, 3].map((n) => ({ score: 1 / n, show: { name: `${q} ${n}`, image: { medium: `${base}/pic/${encodeURIComponent(`${q} ${n}`)}.svg` } } }))),
      );
    } else if (/^\/archive\/\d+\.ts$/.test(p) || /^\/timeshift\/[^/]+\/[^/]+\/\d+\/[\d:-]+\/\d+\.ts$/.test(p)) {
      sendTs();
    } else if (p.startsWith("/logo/")) {
      const c = CHANNELS.find((x) => `/logo/${x.id}.svg` === p);
      if (!c) return void res.writeHead(404).end();
      res.writeHead(200, { "content-type": "image/svg+xml" }).end(logo(c));
    } else if (p === "/player_api.php") {
      if (u.searchParams.get("username") !== USER || u.searchParams.get("password") !== PASS) {
        return void res.writeHead(200, { "content-type": "application/json" }).end(JSON.stringify({ user_info: { auth: 0 } }));
      }
      const action = u.searchParams.get("action");
      const groups = [...new Set(CHANNELS.map((c) => c.group))];
      let body: unknown;
      if (!action) body = { user_info: { auth: 1, status: "Active", allowed_output_formats: ["m3u8", "ts"] }, server_info: { timezone: "UTC" } };
      else if (action === "get_live_categories") body = groups.map((g, i) => ({ category_id: String(i + 1), category_name: g }));
      else if (action === "get_live_streams")
        body = CHANNELS.map((c, i) => ({
          stream_id: c.id,
          name: c.name,
          stream_icon: `${base}/logo/${c.id}.svg`,
          epg_channel_id: c.tvg,
          category_id: String(groups.indexOf(c.group) + 1),
          num: i + 1,
          stream_type: "live",
          ...(o.live && ARCHIVED.has(c.id) ? { tv_archive: 1, tv_archive_duration: 3 } : {}),
        }));
      else if (action === "get_short_epg") {
        const b64 = (t: string) => Buffer.from(t).toString("base64");
        const t0 = Math.floor(now / 1800_000) * 1800_000;
        body = {
          epg_listings: [
            { title: b64("Short Guide Now"), description: b64("What the server itself says is on."), start_timestamp: String(t0 / 1000), stop_timestamp: String(t0 / 1000 + 1800) },
            { title: b64("Short Guide Next"), description: b64(""), start_timestamp: String(t0 / 1000 + 1800), stop_timestamp: String(t0 / 1000 + 3600) },
          ],
        };
      } else body = [];
      res.writeHead(200, { "content-type": "application/json" }).end(JSON.stringify(body));
    } else if (p === "/xmltv.php") {
      res.writeHead(200, { "content-type": "text/xml" }).end(guideXml(now, { live: o.live, base }));
    } else if (/^\/live\/.*\.ts$/.test(p)) {
      sendTs();
    } else if (/^\/live\/.*\.m3u8$/.test(p) || /^\/hls\/\d+\/index\.m3u8$/.test(p)) {
      res
        .writeHead(200, { "content-type": "application/vnd.apple.mpegurl" })
        .end("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-KEY:METHOD=NONE,URI=\"key.bin\"\n#EXTINF:4.0,\nseg1.ts\n#EXTINF:4.0,\n/abs/seg2.ts\n");
    } else if (p.endsWith(".ts")) {
      res.writeHead(200, { "content-type": "video/mp2t" }).end(tsBytes(4));
    } else if (p === "/redirect") {
      res.writeHead(302, { location: "/file.bin" }).end();
    } else if (p === "/file.bin") {
      const data = Buffer.from("0123456789abcdef");
      const m = /bytes=(\d+)-(\d*)/.exec(String(req.headers.range ?? ""));
      if (m) {
        const a = +m[1];
        const b = m[2] ? +m[2] : data.length - 1;
        res.writeHead(206, { "content-range": `bytes ${a}-${b}/${data.length}`, "accept-ranges": "bytes", "content-length": b - a + 1 });
        res.end(data.subarray(a, b + 1));
      } else res.writeHead(200, { "content-length": data.length, "accept-ranges": "bytes" }).end(data);
    } else res.writeHead(404).end();
  });
  return new Promise((resolve) =>
    server.listen(0, "127.0.0.1", () => {
      const port = (server.address() as AddressInfo).port;
      resolve({ base: `http://127.0.0.1:${port}`, requests, close: () => new Promise((r) => server.close(() => r())) });
    }),
  );
}
