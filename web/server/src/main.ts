/**
 * `npm run start`: Homefield in the browser. Listens on 127.0.0.1:8686 unless HOMEFIELD_HOST / HOMEFIELD_PORT say
 * otherwise (HOMEFIELD_HOST=0.0.0.0 to open it to the home network: the proxy then serves anyone on it, so only on a
 * network you trust). HOMEFIELD_DATA sets the data folder (default ~/.homefield-web).
 */

import { startServer } from "./server";

const port = Number(process.env.HOMEFIELD_PORT) || 8686;
const host = process.env.HOMEFIELD_HOST || "127.0.0.1";
const allowedHosts = (process.env.HOMEFIELD_ALLOWED_HOSTS ?? "")
  .split(",")
  .map((s) => s.trim())
  .filter(Boolean);

startServer({ port, host, allowedHosts }).catch((e: Error & { code?: string }) => {
  console.error(e.code === "EADDRINUSE" ? `Port ${port} is in use: set HOMEFIELD_PORT to another.` : e.message);
  process.exit(1);
});
