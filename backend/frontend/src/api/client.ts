import type { ApiError } from "../types/api";

const BASE = (import.meta.env.VITE_API_BASE_URL as string | undefined)?.replace(/\/$/, "") || "";

export function getApiBase() {
  return BASE;
}

export class HttpError extends Error {
  status: number;
  body?: ApiError;
  constructor(status: number, message: string, body?: ApiError) {
    super(message);
    this.status = status;
    this.body = body;
  }
}

type Opts = RequestInit & { auth?: { username: string; password: string } | null };

export async function api<T>(path: string, opts: Opts = {}): Promise<T> {
  const headers = new Headers(opts.headers || {});
  if (!headers.has("Content-Type") && opts.body) headers.set("Content-Type", "application/json");
  if (opts.auth) {
    headers.set("Authorization", "Basic " + btoa(`${opts.auth.username}:${opts.auth.password}`));
  }
  const res = await fetch(`${BASE}${path}`, { ...opts, headers });
  const text = await res.text();
  const data = text ? safeJson(text) : undefined;
  if (!res.ok) {
    const msg = (data as ApiError | undefined)?.message || res.statusText || "Request failed";
    throw new HttpError(res.status, msg, data as ApiError | undefined);
  }
  return data as T;
}

function safeJson(text: string) {
  try {
    return JSON.parse(text);
  } catch {
    return { message: text };
  }
}
