/** The few shapes Movies and TV Shows draw (TorBox's cloud, a playlist's television, the player's buttons). */

const PATHS = {
  cloud: '<path fill="currentColor" d="M7.2 19h10.3a4.5 4.5 0 0 0 .7-8.95A6.4 6.4 0 0 0 5.9 9.3 4.9 4.9 0 0 0 7.2 19z"/>',
  tv: '<rect x="2.5" y="4.5" width="19" height="12.5" rx="2.2" fill="none" stroke="currentColor" stroke-width="2"/><path d="M8 20.5h8" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
  play: '<path fill="currentColor" d="M7 4.6v14.8a.8.8 0 0 0 1.2.7l11.6-7.4a.8.8 0 0 0 0-1.4L8.2 3.9A.8.8 0 0 0 7 4.6z"/>',
  pause: '<path fill="currentColor" d="M6.5 4.5h4v15h-4zM13.5 4.5h4v15h-4z"/>',
  restart: '<path d="M4.5 12a7.5 7.5 0 1 0 2.4-5.5" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/><path d="M4.5 3.8v4.6h4.6" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>',
  plus: '<path d="M12 5v14M5 12h14" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>',
  check: '<path d="m5 12.5 4.5 4.5L19 7.5" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/>',
  film: '<rect x="3" y="5" width="18" height="14" rx="2.5" fill="none" stroke="currentColor" stroke-width="2"/><path fill="currentColor" d="M10 9.2v5.6l4.8-2.8z"/>',
  down: '<path d="m6 9 6 6 6-6" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/>',
  close: '<path d="M6.5 6.5l11 11M17.5 6.5l-11 11" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>',
  back: '<path d="M15 5 8 12l7 7" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/>',
  rewind: '<path d="M4.5 12a7.5 7.5 0 1 0 2.4-5.5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/><path d="M4.5 3.8v4.6h4.6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/><text x="12.2" y="15.6" font-size="7.5" font-weight="700" text-anchor="middle" fill="currentColor" font-family="system-ui,sans-serif">10</text>',
  forward: '<path d="M19.5 12a7.5 7.5 0 1 1-2.4-5.5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/><path d="M19.5 3.8v4.6h-4.6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/><text x="11.8" y="15.6" font-size="7.5" font-weight="700" text-anchor="middle" fill="currentColor" font-family="system-ui,sans-serif">10</text>',
  subs: '<rect x="2.5" y="5" width="19" height="14" rx="3" fill="none" stroke="currentColor" stroke-width="2"/><path d="M10.6 10.3a2.4 2.4 0 1 0 0 3.4M17.1 10.3a2.4 2.4 0 1 0 0 3.4" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round"/>',
  audio: '<path fill="currentColor" d="M3.5 9.3h3.8L12 5.2v13.6l-4.7-4.1H3.5z"/><path d="M15.4 9a4.2 4.2 0 0 1 0 6M18 6.4a7.8 7.8 0 0 1 0 11.2" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
  muted: '<path fill="currentColor" d="M3.5 9.3h3.8L12 5.2v13.6l-4.7-4.1H3.5z"/><path d="m15.5 9.5 5 5M20.5 9.5l-5 5" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
  speed: '<path d="M4.2 16.5a8.3 8.3 0 1 1 15.6 0" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/><path d="m12 14.6 4.2-5" stroke="currentColor" stroke-width="2.3" stroke-linecap="round"/><circle cx="12" cy="14.6" r="1.6" fill="currentColor"/>',
  sources: '<path d="m12 3.8 9 4.9-9 4.9-9-4.9z" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round"/><path d="m3 13.3 9 4.9 9-4.9" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round"/>',
  next: '<path fill="currentColor" d="M5.5 5.2v13.6a.7.7 0 0 0 1.1.6l9.5-6.8a.7.7 0 0 0 0-1.2L6.6 4.6a.7.7 0 0 0-1.1.6z"/><path d="M18.5 5v14" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>',
  pip: '<rect x="2.5" y="4.5" width="19" height="15" rx="2.5" fill="none" stroke="currentColor" stroke-width="2"/><rect x="11.5" y="11" width="7.5" height="6" rx="1.2" fill="currentColor"/>',
  episodes: '<rect x="3" y="4" width="8" height="6" rx="1.5" fill="currentColor"/><rect x="13" y="4" width="8" height="6" rx="1.5" fill="currentColor"/><path d="M3 15h18M3 19.5h12" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
  star: '<path fill="currentColor" d="m12 2.8 2.8 5.9 6.4.8-4.7 4.4 1.2 6.4L12 17.1l-5.7 3.2 1.2-6.4-4.7-4.4 6.4-.8z"/>',
  full: '<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>',
} as const;

export type VodIcon = keyof typeof PATHS;

export function vicon(name: VodIcon, size = 22): SVGElement {
  const s = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  s.setAttribute("viewBox", "0 0 24 24");
  s.setAttribute("width", String(size));
  s.setAttribute("height", String(size));
  s.setAttribute("aria-hidden", "true");
  s.innerHTML = PATHS[name];
  return s;
}
