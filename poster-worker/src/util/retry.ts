/** Retries with exponential backoff, a concurrency limiter, and a sleep that tests can replace. */

export type Sleep = (ms: number) => Promise<void>;

export const realSleep: Sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/** An HTTP failure with its status; network errors have status 0. */
export class HttpError extends Error {
  readonly status: number;
  readonly retryAfterMs: number | null;
  constructor(message: string, status: number, retryAfterMs: number | null = null) {
    super(message);
    this.name = "HttpError";
    this.status = status;
    this.retryAfterMs = retryAfterMs;
  }
}

/** 429, 5xx and network failures (status 0) are worth another try; other 4xx are not. */
export function isRetryable(err: unknown): boolean {
  if (err instanceof HttpError) return err.status === 0 || err.status === 429 || err.status >= 500;
  // fetch() rejects with TypeError on network failures; AbortError on our own timeout.
  return err instanceof TypeError || (err instanceof Error && (err.name === "AbortError" || err.name === "TimeoutError"));
}

export interface RetryOptions {
  /** Total attempts, the first one included (default 4). */
  tries?: number;
  /** First delay in ms (default 1000); doubles each time. */
  baseMs?: number;
  /** Longest single wait in ms (default 30000). */
  maxMs?: number;
  sleep?: Sleep;
  onRetry?: (attempt: number, err: unknown, waitMs: number) => void;
  retryable?: (err: unknown) => boolean;
}

export async function withRetry<T>(fn: (attempt: number) => Promise<T>, opts: RetryOptions = {}): Promise<T> {
  const tries = Math.max(1, opts.tries ?? 4);
  const base = opts.baseMs ?? 1000;
  const max = opts.maxMs ?? 30_000;
  const sleep = opts.sleep ?? realSleep;
  const retryable = opts.retryable ?? isRetryable;
  let lastErr: unknown;
  for (let attempt = 1; attempt <= tries; attempt++) {
    try {
      return await fn(attempt);
    } catch (err) {
      lastErr = err;
      if (attempt >= tries || !retryable(err)) throw err;
      const backoff = Math.min(max, base * 2 ** (attempt - 1));
      const hinted = err instanceof HttpError && err.retryAfterMs !== null ? Math.min(max, err.retryAfterMs) : 0;
      const wait = Math.max(backoff, hinted);
      opts.onRetry?.(attempt, err, wait);
      await sleep(wait);
    }
  }
  throw lastErr;
}

/** Parse a Retry-After header (seconds or an HTTP date) into ms. */
export function retryAfterMs(header: string | null, now: number = Date.now()): number | null {
  if (!header) return null;
  const secs = Number(header);
  if (Number.isFinite(secs)) return Math.max(0, secs * 1000);
  const at = Date.parse(header);
  return Number.isFinite(at) ? Math.max(0, at - now) : null;
}

/** At most `limit` tasks at once; the rest wait in order. */
export function createLimiter(limit: number): <T>(task: () => Promise<T>) => Promise<T> {
  const max = Math.max(1, Math.floor(limit));
  let active = 0;
  const queue: Array<() => void> = [];
  const next = () => {
    if (active >= max) return;
    const run = queue.shift();
    if (run) run();
  };
  return <T>(task: () => Promise<T>) =>
    new Promise<T>((resolve, reject) => {
      queue.push(() => {
        active++;
        task()
          .then(resolve, reject)
          .finally(() => {
            active--;
            next();
          });
      });
      next();
    });
}
