/**
 * A made-up provider of films and series on 127.0.0.1 for the Movies and TV Shows tests and screenshots: an Xtream
 * player API (user "demo", password "demo-pass") with a couple of live channels, film and series catalogues and their
 * pages; and stand-ins for TMDB (/tmdb/3/…, images under /tmdbimg/t/p/…), TorBox (/torbox/v1/api/…) and OpenSubtitles
 * (/os/api/v1/…), each answering only the made-up key it is given. Every title, person, picture and key here is
 * invented; nothing reaches a real service.
 *
 * Plain TypeScript that Node can run with its types stripped (the screenshot script imports it as it is).
 */

import fs from "node:fs";
import http from "node:http";
import type { AddressInfo } from "node:net";

export const USER = "demo";
export const PASS = "demo-pass";
export const KEYS = { tmdb: "fake-tmdb-key-0001", torbox: "fake-torbox-key-0002", opensubtitles: "fake-os-key-0003" };

interface FakeFilm {
  id: number;
  name: string;
  year: number;
  cat: string;
  colour: string;
  rating: number;
  plot: string;
  genre: string;
  minutes: number;
  ext: string;
  added: number;
}

interface FakeShow {
  id: number;
  name: string;
  year: number;
  cat: string;
  colour: string;
  rating: number;
  plot: string;
  genre: string;
  seasons: number[];
}

const DAY = 86_400_000;
const NOW = Date.UTC(2026, 11, 18);

const PLOTS = [
  "A harbour pilot finds a ship that left port forty years ago, and the crew who say no time has passed.",
  "When the last lighthouse on the coast goes dark, its keeper's granddaughter climbs the stairs to find out why.",
  "Two rival night-train conductors must work together when the line's oldest carriage goes missing between stations.",
  "A paper-cutter's shadow puppets start to move on their own, and only her younger brother believes her.",
  "Three brothers inherit a failing salt works and one very large debt to a very patient lender.",
  "An astronomer counting comets notices one that is counting her back.",
  "The clockmaker's daughter repairs every clock in town except the one that stopped the night her father vanished.",
  "Wildfire season comes early to a valley where the fire crew is short of everything but stubbornness.",
];

export const FILMS: FakeFilm[] = [
  ["Glass Harbour", 2024, "1", "#1d4e89", 7.8, "Mystery, Drama", 128],
  ["The Lantern Keeper", 2021, "2", "#a8551e", 7.1, "Drama", 112],
  ["Northern Lights Express", 2019, "3", "#3b2d6b", 6.9, "Comedy, Adventure", 101],
  ["Paper Moons", 2022, "3", "#6b2d4f", 7.4, "Family, Fantasy", 96],
  ["Saltwater Kings", 2018, "2", "#2d6b5a", 6.6, "Comedy, Drama", 104],
  ["Midnight at the Observatory", 2023, "1", "#14213d", 7.9, "Science Fiction", 133],
  ["The Clockmaker's Daughter", 2020, "2", "#7a5c2e", 7.2, "Mystery", 118],
  ["Ember Valley", 2024, "1", "#8c2f1b", 7.0, "Action, Drama", 121],
  ["Quiet Atlas", 2017, "2", "#40506b", 6.8, "Drama", 99],
  ["Copper Skies", 2022, "3", "#b5651d", 7.3, "Adventure", 115],
  ["Driftwood", 2016, "2", "#5d7052", 6.4, "Romance", 92],
  ["The Last Orchard", 2023, "1", "#4f772d", 7.6, "Drama, History", 126],
  ["Tin Rocket", 2021, "3", "#9a3b3b", 6.7, "Family, Animation", 88],
  ["Static Bloom", 2024, "1", "#5e548e", 7.5, "Thriller", 109],
  ["Glass Harbour (2024) 4K", 2024, "4", "#1d4e89", 7.8, "Mystery, Drama", 128],
  ["EN - Midnight at the Observatory [UHD]", 2023, "4", "#14213d", 7.9, "Science Fiction", 133],
].map(([name, year, cat, colour, rating, genre, minutes], i) => ({
  id: 101 + i,
  name: name as string,
  year: year as number,
  cat: cat as string,
  colour: colour as string,
  rating: rating as number,
  plot: PLOTS[i % PLOTS.length],
  genre: genre as string,
  minutes: minutes as number,
  ext: i % 3 === 2 ? "mkv" : "mp4",
  added: Math.floor((NOW - i * 2 * DAY) / 1000),
}));

export const SHOWS: FakeShow[] = [
  ["Paper Lanterns", 2022, "11", "#7b2d26", 8.1, "Drama, Mystery", [1, 2]],
  ["Harbour Lights", 2023, "11", "#1b4965", 7.6, "Crime", [1]],
  ["The Cartographers", 2021, "12", "#5f0f40", 7.9, "Adventure, Documentary", [1, 2]],
  ["Signal & Noise", 2024, "12", "#0b6e4f", 7.2, "Science Fiction", [1]],
  ["Kettle Street", 2020, "13", "#9c6644", 7.0, "Comedy, Family", [1, 2, 3]],
].map(([name, year, cat, colour, rating, genre, seasons], i) => ({
  id: 501 + i,
  name: name as string,
  year: year as number,
  cat: cat as string,
  colour: colour as string,
  rating: rating as number,
  plot: PLOTS[(i + 3) % PLOTS.length],
  genre: genre as string,
  seasons: seasons as number[],
}));

const EPISODE_NAMES = ["The Arrival", "Low Tide", "A Map of Nowhere", "Lanterns Out", "What the River Kept", "The Long Way Round", "Night Shift", "Homecoming"];
const PEOPLE = ["Ada Merrow", "Tomas Kell", "Rina Okafor", "Jonah Pike", "Lena Varga", "Samuel Achterberg", "Mira Castell", "Oskar Lind", "Priya Nandakumar", "Felix Rowe"];

function clean(name: string): string {
  return name.replace(/^EN - /, "").replace(/\s*\(\d{4}\).*$/, "").replace(/\s*\[UHD\]$/, "");
}

/** A poster (2:3) or a wide picture (16:9): the title's colour, soft shapes and its name. */
export function art(title: string, colour: string, wide: boolean): string {
  const w = wide ? 1280 : 500;
  const h = wide ? 720 : 750;
  const words = clean(title).split(" ");
  const lines: string[] = [];
  for (const word of words) {
    const last = lines[lines.length - 1];
    if (last && (last + " " + word).length <= (wide ? 22 : 12)) lines[lines.length - 1] = last + " " + word;
    else lines.push(word);
  }
  const size = wide ? 64 : 58;
  const y0 = wide ? h - 120 - (lines.length - 1) * size : h - 90 - (lines.length - 1) * size;
  const text = lines
    .map((l, i) => `<text x="${wide ? 80 : w / 2}" y="${y0 + i * size}" font-family="Georgia, serif" font-weight="bold" font-size="${size}" fill="#fff" text-anchor="${wide ? "start" : "middle"}">${l.replace(/&/g, "&amp;")}</text>`)
    .join("");
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="0 0 ${w} ${h}">
<defs><linearGradient id="g" x1="0" y1="0" x2="0.6" y2="1"><stop offset="0" stop-color="${colour}"/><stop offset="1" stop-color="#07070a"/></linearGradient>
<radialGradient id="r" cx="0.7" cy="0.3" r="0.6"><stop offset="0" stop-color="#ffffff" stop-opacity="0.35"/><stop offset="1" stop-color="#ffffff" stop-opacity="0"/></radialGradient></defs>
<rect width="${w}" height="${h}" fill="url(#g)"/><rect width="${w}" height="${h}" fill="url(#r)"/>
<circle cx="${w * 0.72}" cy="${h * 0.3}" r="${Math.min(w, h) * 0.18}" fill="#fff" fill-opacity="0.12"/>
<path d="M0 ${h * 0.72} Q ${w * 0.3} ${h * 0.6} ${w * 0.55} ${h * 0.7} T ${w} ${h * 0.66} V ${h} H 0 Z" fill="#000" fill-opacity="0.35"/>
${text}</svg>`;
}

function logoArt(title: string): string {
  // As wide as its name, as a real logo is (about 60 units a capital at this size).
  const name = clean(title).toUpperCase();
  const w = Math.max(240, name.length * 60 + 40);
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="160" viewBox="0 0 ${w} 160"><text x="${w / 2}" y="112" font-family="Georgia, serif" font-weight="bold" font-size="76" letter-spacing="4" fill="#fff" text-anchor="middle">${name.replace(/&/g, "&amp;")}</text></svg>`;
}

function face(name: string): string {
  const hue = [...name].reduce((a, c) => a + c.charCodeAt(0), 0) % 360;
  const initials = name.split(" ").map((w) => w[0]).join("");
  return `<svg xmlns="http://www.w3.org/2000/svg" width="185" height="278"><rect width="185" height="278" fill="hsl(${hue},35%,35%)"/><circle cx="92" cy="110" r="52" fill="hsl(${hue},30%,60%)"/><rect x="30" y="175" width="125" height="120" rx="60" fill="hsl(${hue},30%,60%)"/><text x="92" y="125" font-family="Arial" font-weight="bold" font-size="40" fill="#fff" text-anchor="middle">${initials}</text></svg>`;
}

function still(show: string, season: number, ep: number, colour: string): string {
  return `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="225"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="${colour}"/><stop offset="1" stop-color="#111"/></linearGradient></defs><rect width="400" height="225" fill="url(#g)"/><circle cx="${80 + ((season * 7 + ep * 13) % 240)}" cy="90" r="46" fill="#fff" fill-opacity="0.15"/><text x="20" y="205" font-family="Arial" font-weight="bold" font-size="22" fill="#fff" fill-opacity="0.85">${show.replace(/&/g, "&amp;")} · ${season}x${String(ep).padStart(2, "0")}</text></svg>`;
}

function episodesOf(s: FakeShow, season: number): number {
  return season === 1 ? 6 : 4;
}

/** A video-like page for the trailer's frame in the screenshots (the real one is YouTube's official embed). */
export const TRAILER_HTML = `<!doctype html><html><body style="margin:0;background:#000;overflow:hidden">
<div style="position:absolute;inset:0;background:linear-gradient(120deg,#1d4e89,#0b0b12 55%,#8c2f1b);"></div>
<div style="position:absolute;left:8%;bottom:14%;color:#fff;font:600 28px Georgia,serif;letter-spacing:.2em;opacity:.85">OFFICIAL TRAILER</div></body></html>`;

export interface FakeVod {
  base: string;
  requests: Array<{ url: string; headers: http.IncomingHttpHeaders }>;
  close(): Promise<void>;
}

/** videoFile: a real MP4 for the films and episodes (the screenshot script makes one with ffmpeg); else 16 bytes. */
export function startFakeVod(o: { videoFile?: string } = {}): Promise<FakeVod> {
  const requests: FakeVod["requests"] = [];
  const server = http.createServer((req, res) => {
    requests.push({ url: req.url ?? "", headers: req.headers });
    const u = new URL(req.url ?? "/", "http://x");
    const base = `http://${req.headers.host}`;
    const p = u.pathname;
    const json = (body: unknown, status = 200) => res.writeHead(status, { "content-type": "application/json" }).end(JSON.stringify(body));
    const svg = (s: string) => res.writeHead(200, { "content-type": "image/svg+xml", "cache-control": "max-age=3600" }).end(s);

    if (p === "/player_api.php") {
      if (u.searchParams.get("username") !== USER || u.searchParams.get("password") !== PASS) return json({ user_info: { auth: 0 } });
      const action = u.searchParams.get("action");
      if (!action) return json({ user_info: { auth: 1, status: "Active", allowed_output_formats: ["ts", "m3u8"] }, server_info: { timezone: "UTC" } });
      if (action === "get_live_categories") return json([{ category_id: "1", category_name: "News" }]);
      if (action === "get_live_streams")
        return json([
          { stream_id: 1, name: "Homefield News", stream_icon: "", epg_channel_id: "", category_id: "1", num: 1, stream_type: "live" },
          { stream_id: 2, name: "Film Four Ever", stream_icon: "", epg_channel_id: "", category_id: "1", num: 2, stream_type: "live" },
        ]);
      if (action === "get_vod_categories")
        return json([
          { category_id: "1", category_name: "New Releases" },
          { category_id: "2", category_name: "Drama" },
          { category_id: "3", category_name: "Family & Comedy" },
          { category_id: "4", category_name: "4K UHD" },
        ]);
      if (action === "get_series_categories")
        return json([
          { category_id: "11", category_name: "Drama Series" },
          { category_id: "12", category_name: "Documentary & Sci-Fi" },
          { category_id: "13", category_name: "Comedy" },
        ]);
      if (action === "get_vod_streams")
        return json(
          FILMS.map((f) => ({
            num: f.id,
            name: f.name,
            stream_type: "movie",
            stream_id: f.id,
            stream_icon: `${base}/poster/m${f.id}.svg`,
            rating: String(f.rating),
            added: String(f.added),
            category_id: f.cat,
            container_extension: f.ext,
          })),
        );
      if (action === "get_series")
        return json(
          SHOWS.map((s) => ({
            series_id: s.id,
            name: s.name,
            cover: `${base}/poster/s${s.id}.svg`,
            plot: s.plot,
            rating: String(s.rating),
            releaseDate: `${s.year}-03-01`,
            last_modified: String(Math.floor((NOW - (s.id - 500) * DAY) / 1000)),
            category_id: s.cat,
            backdrop_path: [`${base}/backdrop/s${s.id}.svg`],
          })),
        );
      if (action === "get_vod_info") {
        const f = FILMS.find((x) => String(x.id) === u.searchParams.get("vod_id"));
        if (!f) return json({ info: [] });
        const cast = PEOPLE.slice(f.id % 4, (f.id % 4) + 5).join(", ");
        return json({
          info: {
            movie_image: `${base}/poster/m${f.id}.svg`,
            backdrop_path: [`${base}/backdrop/m${f.id}.svg`],
            plot: f.plot,
            genre: f.genre,
            cast,
            director: PEOPLE[(f.id + 5) % PEOPLE.length],
            releasedate: `${f.year}-05-12`,
            rating: String(f.rating),
            duration_secs: f.minutes * 60,
            duration: `0${Math.floor(f.minutes / 60)}:${String(f.minutes % 60).padStart(2, "0")}:00`,
            youtube_trailer: "",
            tmdb_id: "",
            video: { height: f.cat === "4" ? 2160 : 1080, color_transfer: f.cat === "4" ? "smpte2084" : "bt709" },
            audio: { codec_name: f.cat === "4" ? "eac3" : "aac", channels: f.cat === "4" ? 6 : 2 },
            bitrate: f.cat === "4" ? 18000 : 6000,
          },
          movie_data: { stream_id: f.id, name: f.name, container_extension: f.ext },
        });
      }
      if (action === "get_series_info") {
        const s = SHOWS.find((x) => String(x.id) === u.searchParams.get("series_id"));
        if (!s) return json({ info: {}, episodes: {} });
        const episodes: Record<string, unknown[]> = {};
        for (const season of s.seasons) {
          episodes[String(season)] = Array.from({ length: episodesOf(s, season) }, (_, i) => ({
            id: String(s.id * 100 + season * 10 + i + 1),
            episode_num: i + 1,
            title: `${s.name} - S${String(season).padStart(2, "0")}E${String(i + 1).padStart(2, "0")} - ${EPISODE_NAMES[(i + season) % EPISODE_NAMES.length]}`,
            container_extension: "mp4",
            season,
            info: {
              plot: `${EPISODE_NAMES[(i + season) % EPISODE_NAMES.length]}: ${PLOTS[(i + s.id) % PLOTS.length]}`,
              movie_image: `${base}/still/${s.id}/${season}/${i + 1}.svg`,
              duration_secs: 2700 + i * 120,
              releasedate: `${s.year + season - 1}-0${(i % 8) + 1}-1${i % 9}`,
            },
          }));
        }
        return json({
          seasons: s.seasons.map((n) => ({ season_number: n, name: `Season ${n}` })),
          info: {
            name: s.name,
            cover: `${base}/poster/s${s.id}.svg`,
            plot: s.plot,
            cast: PEOPLE.slice(s.id % 5, (s.id % 5) + 4).join(", "),
            director: PEOPLE[(s.id + 3) % PEOPLE.length],
            genre: s.genre,
            releaseDate: `${s.year}-03-01`,
            rating: String(s.rating),
            backdrop_path: [`${base}/backdrop/s${s.id}.svg`],
            episode_run_time: "45",
          },
          episodes,
        });
      }
      return json([]);
    }

    if (/^\/(movie|series)\/[^/]+\/[^/]+\/\d+\.\w+$/.test(p) || /^\/tbfile\/\d+\.\w+$/.test(p)) {
      if (!p.startsWith("/tbfile/") && !p.includes(`/${USER}/${PASS}/`)) return void res.writeHead(403).end();
      const data = o.videoFile ? fs.readFileSync(o.videoFile) : Buffer.from("0123456789abcdef");
      const type = o.videoFile ? "video/mp4" : "application/octet-stream";
      const m = /bytes=(\d+)-(\d*)/.exec(String(req.headers.range ?? ""));
      if (m) {
        const a = +m[1];
        const b = m[2] ? Math.min(+m[2], data.length - 1) : data.length - 1;
        res.writeHead(206, { "content-type": type, "content-range": `bytes ${a}-${b}/${data.length}`, "accept-ranges": "bytes", "content-length": b - a + 1 });
        return void res.end(data.subarray(a, b + 1));
      }
      res.writeHead(200, { "content-type": type, "content-length": data.length, "accept-ranges": "bytes" });
      return void res.end(req.method === "HEAD" ? undefined : data);
    }

    let m: RegExpExecArray | null;
    if ((m = /^\/(poster|backdrop)\/([ms])(\d+)\.svg$/.exec(p))) {
      const list = m[2] === "m" ? FILMS : SHOWS;
      const t = list.find((x) => x.id === +m![3]);
      if (!t) return void res.writeHead(404).end();
      return svg(art(t.name, t.colour, m[1] === "backdrop"));
    }
    if ((m = /^\/still\/(\d+)\/(\d+)\/(\d+)\.svg$/.exec(p))) {
      const s = SHOWS.find((x) => x.id === +m![1]);
      return svg(still(s?.name ?? "", +m[2], +m[3], s?.colour ?? "#333"));
    }

    // ---- TMDB ----------------------------------------------------------------------------------------------------
    if (p.startsWith("/tmdbimg/")) {
      const file = p.split("/").pop() ?? "";
      if ((m = /^(poster|backdrop|logo)-([ms])(\d+)\./.exec(file))) {
        const list = m[2] === "m" ? FILMS : SHOWS;
        const t = list.find((x) => x.id === +m![3]);
        if (!t) return void res.writeHead(404).end();
        return svg(m[1] === "logo" ? logoArt(t.name) : art(t.name, t.colour, m[1] === "backdrop"));
      }
      if ((m = /^face-(\d+)\./.exec(file))) return svg(face(PEOPLE[+m[1] % PEOPLE.length]));
      if ((m = /^still-(\d+)-(\d+)-(\d+)\./.exec(file))) {
        const s = SHOWS.find((x) => x.id === +m![1]);
        return svg(still(s?.name ?? "", +m[2], +m[3], s?.colour ?? "#333"));
      }
      return void res.writeHead(404).end();
    }
    if (p.startsWith("/tmdb/3/")) {
      if (u.searchParams.get("api_key") !== KEYS.tmdb) return json({ status_message: "Invalid API key" }, 401);
      const path = p.slice("/tmdb/3/".length);
      const films = FILMS.filter((f) => f.cat !== "4");
      const tmdbFilm = (f: FakeFilm) => ({
        id: 9000 + f.id,
        title: clean(f.name),
        original_title: clean(f.name),
        release_date: `${f.year}-05-12`,
        poster_path: `/poster-m${f.id}.svg`,
        backdrop_path: `/backdrop-m${f.id}.svg`,
        overview: f.plot,
        vote_average: f.rating,
      });
      const tmdbShow = (s: FakeShow) => ({
        id: 9000 + s.id,
        name: s.name,
        original_name: s.name,
        first_air_date: `${s.year}-03-01`,
        poster_path: `/poster-s${s.id}.svg`,
        backdrop_path: `/backdrop-s${s.id}.svg`,
        overview: s.plot,
        vote_average: s.rating,
      });
      if (path === "configuration") return json({ images: {} });
      if (path === "search/movie" || path === "search/tv") {
        const q = (u.searchParams.get("query") ?? "").toLowerCase();
        const results = path === "search/movie" ? films.filter((f) => clean(f.name).toLowerCase() === q).map(tmdbFilm) : SHOWS.filter((s) => s.name.toLowerCase() === q).map(tmdbShow);
        return json({ page: 1, results, total_results: results.length });
      }
      if ((m = /^trending\/(movie|tv)\/(day|week)$/.exec(path))) {
        if (u.searchParams.get("page") === "2") return json({ page: 2, results: [] });
        const day = m[2] === "day";
        const results =
          m[1] === "movie"
            ? [...films].sort((a, b) => (day ? b.rating - a.rating : b.year - a.year)).map(tmdbFilm)
            : [...SHOWS].sort((a, b) => (day ? b.rating - a.rating : b.year - a.year)).map(tmdbShow);
        // One the playlist hasn't: left out of the rows.
        results.splice(1, 0, { id: 1, title: "A Film Nobody Has", name: "A Show Nobody Has", release_date: "2025-01-01", first_air_date: "2025-01-01" } as never);
        return json({ page: 1, results });
      }
      if ((m = /^(movie|tv)\/(\d+)$/.exec(path))) {
        const id = +m[2] - 9000;
        const tv = m[1] === "tv";
        const t = tv ? SHOWS.find((s) => s.id === id) : films.find((f) => f.id === id);
        if (!t) return json({ status_message: "Not found" }, 404);
        const kind = tv ? "s" : "m";
        const others = tv ? SHOWS.filter((s) => s.id !== id).map(tmdbShow) : films.filter((f) => f.id !== id).slice(0, 8).map(tmdbFilm);
        const body: Record<string, unknown> = {
          ...(tv ? tmdbShow(t as FakeShow) : tmdbFilm(t as FakeFilm)),
          genres: t.genre.split(", ").map((g, i) => ({ id: i, name: g })),
          runtime: tv ? undefined : (t as FakeFilm).minutes,
          episode_run_time: tv ? [45] : undefined,
          last_air_date: tv ? `${t.year + (t as FakeShow).seasons.length - 1}-11-20` : undefined,
          seasons: tv ? (t as FakeShow).seasons.map((n) => ({ season_number: n, poster_path: `/poster-s${t.id}.svg` })) : undefined,
          imdb_id: tv ? undefined : `tt0${7000000 + t.id}`,
          external_ids: tv ? { imdb_id: `tt0${7100000 + t.id}` } : undefined,
          credits: { cast: PEOPLE.slice(0, 8).map((name, i) => ({ name, character: ["The Pilot", "Harbour Master", "Mara", "The Lender", "Captain Ives", "Young Tom", "The Archivist", "Narrator"][i], profile_path: `/face-${i}.svg` })) },
          images: { logos: [{ iso_639_1: "en", file_path: `/logo-${kind}${t.id}.png` }] },
          videos: { results: [{ site: "YouTube", key: "Hf0aBcDeF12", name: "Official Trailer", type: "Trailer", official: true }, { site: "YouTube", key: "Zz9yXwVu876", name: "First Look", type: "Teaser", official: true }] },
          recommendations: { results: others },
          release_dates: tv ? undefined : { results: [{ iso_3166_1: "GB", release_dates: [{ certification: "12A" }] }] },
          content_ratings: tv ? { results: [{ iso_3166_1: "GB", rating: "15" }] } : undefined,
        };
        return json(body);
      }
      if ((m = /^tv\/(\d+)\/season\/(\d+)$/.exec(path))) {
        const s = SHOWS.find((x) => x.id === +m![1] - 9000);
        if (!s) return json({}, 404);
        const season = +m[2];
        return json({
          episodes: Array.from({ length: episodesOf(s, season) }, (_, i) => ({
            episode_number: i + 1,
            name: EPISODE_NAMES[(i + season) % EPISODE_NAMES.length],
            overview: PLOTS[(i + s.id) % PLOTS.length],
            still_path: `/still-${s.id}-${season}-${i + 1}.svg`,
            air_date: `${s.year + season - 1}-0${(i % 8) + 1}-1${i % 9}`,
            runtime: 45 + i,
          })),
        });
      }
      return json({ status_message: "Not found" }, 404);
    }

    // ---- TorBox --------------------------------------------------------------------------------------------------
    if (p.startsWith("/torbox/v1/api/")) {
      if (req.headers.authorization !== `Bearer ${KEYS.torbox}` && u.searchParams.get("token") !== KEYS.torbox) return json({ success: false, error: "BAD_TOKEN" }, 401);
      const path = p.slice("/torbox/v1/api/".length);
      const GB = 1024 ** 3;
      if (path === "torrents/mylist")
        return json({
          success: true,
          data: [
            { id: 11, name: "Glass.Harbour.2024.2160p.WEB-DL.DV.HDR.DDP5.1.Atmos-FAKE", download_finished: true, created_at: "2026-12-10T10:00:00Z", files: [{ id: 1, name: "Glass.Harbour.2024.2160p.WEB-DL.DV.HDR.DDP5.1.Atmos-FAKE/Glass.Harbour.2024.2160p.WEB-DL.DV.HDR.DDP5.1.Atmos-FAKE.mkv", short_name: "Glass.Harbour.2024.2160p.WEB-DL.DV.HDR.DDP5.1.Atmos-FAKE.mkv", size: 18.4 * GB }] },
            { id: 12, name: "Glass Harbour 2024 1080p BluRay x264 DTS-HD MA 5.1", download_finished: true, created_at: "2026-12-09T10:00:00Z", files: [{ id: 1, name: "Glass Harbour 2024 1080p BluRay x264 DTS-HD MA 5.1.mp4", size: 9.2 * GB }, { id: 2, name: "Sample.mkv", size: 40 * 1024 * 1024 }] },
            { id: 13, name: "Paper.Lanterns.S01.1080p.WEB.h264-FAKE", download_finished: true, created_at: "2026-12-08T10:00:00Z", files: [1, 2, 3].map((e) => ({ id: e, name: `Paper.Lanterns.S01.1080p.WEB.h264-FAKE/Paper.Lanterns.S01E0${e}.1080p.WEB.h264-FAKE.mkv`, size: 1.6 * GB })) },
            { id: 14, name: "Velvet.Thunder.2023.1080p.WEB-DL.DDP5.1-FAKE", download_finished: true, created_at: "2026-12-15T10:00:00Z", files: [{ id: 1, name: "Velvet.Thunder.2023.1080p.WEB-DL.DDP5.1-FAKE.mp4", size: 5.1 * GB }] },
            { id: 15, name: "Not.Done.Yet.2025.1080p", download_finished: false, files: [{ id: 1, name: "Not.Done.Yet.2025.1080p.mkv", size: 3 * GB }] },
            // An episode the playlist hasn't got: the series' page adds it, with TorBox's cloud.
            { id: 16, name: "Paper.Lanterns.S02E05.1080p.WEB.h264-FAKE", download_finished: true, created_at: "2026-12-07T10:00:00Z", files: [{ id: 1, name: "Paper.Lanterns.S02E05.1080p.WEB.h264-FAKE.mkv", size: 1.5 * GB }] },
          ],
        });
      if (path === "usenet/mylist") return json({ success: true, data: [] });
      if (path === "webdl/mylist") return json({ success: false, error: "PLAN_RESTRICTED_FEATURE" }, 403);
      if (/^(torrents|usenet|webdl)\/requestdl$/.test(path)) {
        const id = Number(u.searchParams.get("torrent_id") ?? u.searchParams.get("usenet_id") ?? u.searchParams.get("web_id")) * 10 + Number(u.searchParams.get("file_id"));
        return json({ success: true, data: `${base}/tbfile/${id}.mp4` });
      }
      return json({ success: false, error: "NOT_FOUND" }, 404);
    }

    // ---- OpenSubtitles -------------------------------------------------------------------------------------------
    if (p.startsWith("/os/api/v1/")) {
      if (req.headers["api-key"] !== KEYS.opensubtitles) return json({ message: "You cannot consume this service" }, 403);
      const path = p.slice("/os/api/v1/".length);
      if (path === "infos/languages") return json({ data: [{ language_code: "en" }] });
      if (path === "subtitles") {
        const file = (id: number, lang: string, extra: Record<string, unknown>) => ({ attributes: { language: lang, download_count: 1000 + id, from_trusted: id % 2 === 0, release: `Release.${id}.1080p.WEB`, files: [{ file_id: id, file_name: `release-${id}.srt` }], ...extra } });
        return json({ data: [file(301, "fr", {}), file(302, "en", { hearing_impaired: true }), file(303, "en", { download_count: 54321 }), file(304, "en", { machine_translated: true })] });
      }
      if (path === "download" && req.method === "POST") {
        let b = "";
        req.on("data", (c) => (b += c));
        req.on("end", () => {
          const id = Number(JSON.parse(b || "{}").file_id) || 0;
          json({ link: `${base}/osfile/${id}.srt`, remaining: 19 });
        });
        return;
      }
      return json({ message: "Not found" }, 404);
    }
    if ((m = /^\/osfile\/(\d+)\.srt$/.exec(p))) {
      const lines = ["1", "00:00:00,500 --> 00:00:04,000", "Where does the harbour go at night?", "", "2", "00:00:04,500 --> 00:00:09,000", "{\\an8}Out past the lights, <i>where nobody looks.</i>", "", "3", "00:00:09,500 --> 00:00:30,000", "Subtitle file " + m[1], ""];
      return void res.writeHead(200, { "content-type": "application/x-subrip" }).end("\uFEFF" + lines.join("\r\n"));
    }
    res.writeHead(404).end();
  });
  return new Promise((resolve) =>
    server.listen(0, "127.0.0.1", () => {
      const port = (server.address() as AddressInfo).port;
      resolve({ base: `http://127.0.0.1:${port}`, requests, close: () => new Promise((r) => server.close(() => r())) });
    }),
  );
}

/** Points the server's outside services at a fake one (the tests and the screenshot script). */
export function fakeEndpoints(base: string): { tmdb: string; tmdbImages: string; torbox: string; opensubtitles: string } {
  return { tmdb: base + "/tmdb/3/", tmdbImages: base + "/tmdbimg/t/p/", torbox: base + "/torbox/v1/api/", opensubtitles: base + "/os/api/v1/" };
}
