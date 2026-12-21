/** The few HTTP helpers Live TV's routes use (as server.ts's own): JSON in and out, errors with logins taken out. */

import type { IncomingMessage, ServerResponse } from "node:http";
import { redact } from "../redact";

export function sendJson(res: ServerResponse, status: number, body: unknown): void {
  res.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff" });
  res.end(JSON.stringify(body));
}

export function fail(res: ServerResponse, status: number, message: string): void {
  sendJson(res, status, { error: redact(message) });
}

/** A JSON body (JSON only: a plain form post from another site can't send it without a preflight, never answered). */
export async function readJson<T>(req: IncomingMessage, limit = 200_000): Promise<T> {
  const ct = String(req.headers["content-type"] ?? "");
  if (!ct.toLowerCase().startsWith("application/json")) throw new Error("Send JSON");
  const chunks: Buffer[] = [];
  let n = 0;
  for await (const c of req) {
    n += (c as Buffer).length;
    if (n > limit) throw new Error("Too big");
    chunks.push(c as Buffer);
  }
  const v = JSON.parse(Buffer.concat(chunks).toString("utf8") || "null");
  if (!v || typeof v !== "object") throw new Error("Send an object");
  return v as T;
}
