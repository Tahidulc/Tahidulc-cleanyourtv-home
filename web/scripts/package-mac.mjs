// `npm run mac`: Homefield.app for macOS, Apple silicon (arm64) and Intel (x64), as unsigned zips in dist-mac/, with
// Homefield's own icon (scripts/make-icon.mjs draws it into dist-mac/icon/ first).
// Runs on Linux or macOS (electron-packager downloads Electron for darwin the first time). The app is not signed or
// notarised: on the Mac, right-click Homefield.app and choose Open the first time (or System Settings → Privacy &
// Security → Open Anyway).

import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";
import { makeIcon } from "./make-icon.mjs";

const require = createRequire(import.meta.url);
const web = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const out = path.join(web, "dist-mac");
const { packager } = require("@electron/packager");
const pkg = JSON.parse(fs.readFileSync(path.join(web, "package.json"), "utf8"));

if (!fs.existsSync(path.join(web, "dist/server/server/src/server.js")) || !fs.existsSync(path.join(web, "dist/app/index.html"))) {
  console.error("Build first: npm run build");
  process.exit(1);
}

const icon = makeIcon(path.join(out, "icon"));
const keep = /^\/(dist(\/(app|server)(\/|$)|$)|mac(\/|$)|package\.json$|node_modules(\/|$))/;
const paths = await packager({
  dir: web,
  out,
  name: "Homefield",
  executableName: "Homefield",
  appBundleId: "org.homefield.web",
  appCategoryType: "public.app-category.entertainment",
  appVersion: pkg.version,
  icon,
  electronVersion: pkg.devDependencies.electron.replace(/^[^\d]*/, ""),
  platform: "darwin",
  arch: ["arm64", "x64"],
  overwrite: true,
  asar: true,
  prune: true,
  ignore: (p) => p !== "" && (!keep.test(p) || /^\/node_modules\/(\.bin|\.vite|\.package-lock\.json)/.test(p)),
});

for (const dir of paths) {
  const zip = path.join(out, path.basename(dir) + ".zip");
  fs.rmSync(zip, { force: true });
  // -y keeps the frameworks' symlinks, as a Mac app needs.
  execFileSync("zip", ["-qry", zip, "Homefield.app"], { cwd: dir });
  console.log("made", zip, `(${(fs.statSync(zip).size / 1e6).toFixed(1)} MB, unsigned)`);
}
