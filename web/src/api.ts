// Talks to the server. Every change carries the form token, which other sites can't read, so they can't forge one.

import type { Me } from "./types.ts";

/** Something the server refused. The page has the words for each kind. */
export class Problem extends Error {
  constructor(
    readonly status: number,
    readonly kind: string,
    readonly fields: string[] = [],
  ) {
    super(kind);
  }
}

let formToken = "";

export async function getMe(signal?: AbortSignal): Promise<Me> {
  const me = await get<Me>("/api/me", signal);
  formToken = me.formToken;
  return me;
}

export async function get<T>(path: string, signal?: AbortSignal): Promise<T> {
  return read<T>(await fetch(path, { signal }));
}

export const post = <T = void>(path: string, body?: unknown) => send<T>("POST", path, body);
export const put = <T = void>(path: string, body?: unknown) => send<T>("PUT", path, body);
export const remove = <T = void>(path: string) => send<T>("DELETE", path);

async function send<T>(method: string, path: string, body?: unknown): Promise<T> {
  try {
    return await sendOnce<T>(method, path, body);
  } catch (e) {
    // The token changes when someone signs in, maybe in another tab. Get the new one and try once more.
    if (!(e instanceof Problem && e.kind === "FORM_TOKEN")) throw e;
    await getMe();
    return sendOnce<T>(method, path, body);
  }
}

async function sendOnce<T>(method: string, path: string, body: unknown): Promise<T> {
  const headers: Record<string, string> = { "X-Form-Token": formToken };
  const isFile = body instanceof FormData;
  if (body !== undefined && !isFile) headers["Content-Type"] = "application/json";
  return read<T>(await fetch(path, { method, headers, body: isFile ? body : JSON.stringify(body) }));
}

async function read<T>(response: Response): Promise<T> {
  if (response.ok) return (response.status === 204 ? undefined : await response.json()) as T;
  const { problem = "UNKNOWN", fields = [] } = await response.json().catch(() => ({}));
  throw new Problem(response.status, problem, fields);
}

const MAX_FILE = 25 * 1024 * 1024;

/** Looks at the size first, so nobody waits for an upload that would be refused. */
export async function upload(method: "POST" | "PUT", path: string, file: File): Promise<void> {
  if (file.size === 0) throw new Problem(400, "EMPTY");
  if (file.size > MAX_FILE) throw new Problem(413, "TOO_BIG");
  const body = new FormData();
  body.append("file", file);
  await send(method, path, body);
}

/** Goes to an address the server answers itself, such as /home. Never finishes, because the page is on its way out. */
export function leaveTo(address: string): Promise<never> {
  window.location.assign(address);
  return new Promise(() => {});
}
