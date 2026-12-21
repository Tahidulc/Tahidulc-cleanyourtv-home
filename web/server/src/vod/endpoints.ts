/**
 * Where the outside services live. The tests and the screenshot script point these at a made-up server on 127.0.0.1
 * (server/test/fakeVod.ts); nothing else changes them.
 */
export const endpoints = {
  tmdb: "https://api.themoviedb.org/3/",
  tmdbImages: "https://image.tmdb.org/t/p/",
  torbox: "https://api.torbox.app/v1/api/",
  opensubtitles: "https://api.opensubtitles.com/api/v1/",
};
