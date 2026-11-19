export interface SessionInfo {
  user: { username: string; isAdmin: boolean };
  csrfToken: string;
}

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    public readonly retryAfter?: number,
  ) {
    super(code);
  }
}

let csrfToken = "";

async function request<T>(method: string, url: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (method !== "GET" && csrfToken) headers["X-CSRF-Token"] = csrfToken;
  const res = await fetch(url, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    credentials: "same-origin",
  });
  const data = (await res.json().catch(() => ({}))) as Record<string, unknown>;
  if (!res.ok) {
    throw new ApiError(res.status, String(data.error ?? "erro"), data.retryAfter as number | undefined);
  }
  return data as T;
}

export async function getSession(): Promise<SessionInfo | null> {
  try {
    const s = await request<SessionInfo>("GET", "/api/session");
    csrfToken = s.csrfToken;
    return s;
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) return null;
    throw e;
  }
}

export async function login(username: string, password: string): Promise<SessionInfo> {
  const s = await request<SessionInfo>("POST", "/api/login", { username, password });
  csrfToken = s.csrfToken;
  return s;
}

export async function logout(): Promise<void> {
  await request("POST", "/api/logout");
  csrfToken = "";
}
