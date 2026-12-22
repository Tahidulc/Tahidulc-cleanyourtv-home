/**
 * Proves nothing is hard-coded: no athlete, coach, team or venue name from the fixtures appears anywhere in the
 * worker's source (src/**\/*.ts, the pose helper py/*.py). People, kits and venues all come from ESPN at run time.
 */
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

const ROOT = join(import.meta.dirname, "..");

function files(dir: string, ext: RegExp): string[] {
  const out: string[] = [];
  for (const name of readdirSync(dir)) {
    const p = join(dir, name);
    if (statSync(p).isDirectory()) out.push(...files(p, ext));
    else if (ext.test(name)) out.push(p);
  }
  return out;
}

type J = unknown;

function collect(node: J, names: Set<string>, ctx = ""): void {
  if (Array.isArray(node)) {
    for (const x of node) collect(x, names, ctx);
    return;
  }
  if (!node || typeof node !== "object") return;
  const o = node as Record<string, J>;
  const add = (v: J) => {
    if (typeof v === "string" && v.trim().length >= 4) names.add(v.trim());
  };
  if (ctx === "athlete" || ctx === "athletes" || ctx === "items") {
    add(o.fullName);
    add(o.displayName);
  }
  if (ctx === "coach" && typeof o.firstName === "string") add(`${o.firstName} ${o.lastName}`);
  if (ctx === "team") add(o.displayName);
  if (ctx === "venue" || ctx === "circuit") add(o.fullName);
  for (const [k, v] of Object.entries(o)) collect(v, names, k);
}

describe("no hard-coded people, kits or venues", () => {
  const names = new Set<string>();
  for (const f of readdirSync(join(ROOT, "test", "fixtures")).filter((x) => x.endsWith(".json"))) {
    const bundle = JSON.parse(readFileSync(join(ROOT, "test", "fixtures", f), "utf8")) as { responses: J };
    collect(bundle.responses, names);
  }
  const sources = [...files(join(ROOT, "src"), /\.ts$/), ...files(join(ROOT, "py"), /\.py$/)];

  it("collects the fixtures' athletes, coaches, teams and venues", () => {
    expect(names.size).toBeGreaterThan(60);
    expect(names).toContain("Arsenal");
    expect(names).toContain("Emirates Stadium");
    expect(sources.some((s) => s.endsWith("poses.py"))).toBe(true);
    expect(sources.some((s) => s.endsWith(join("poses", "stage.ts")))).toBe(true);
  });

  it("finds none of them in src/**/*.ts or py/*.py", () => {
    const hits: string[] = [];
    for (const file of sources) {
      const text = readFileSync(file, "utf8").toLowerCase();
      for (const n of names) {
        const re = new RegExp(`(^|[^\\p{L}\\p{N}])${n.toLowerCase().replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}($|[^\\p{L}\\p{N}])`, "u");
        if (re.test(text)) hits.push(`${file.slice(ROOT.length + 1)}: ${n}`);
      }
    }
    expect(hits).toEqual([]);
  });
});
