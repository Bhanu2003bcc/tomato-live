import type { NextRequest } from "next/server";
import { NextResponse } from "next/server";
import { readSession, SESSION_COOKIE } from "./session";

/** The version of the backend this app was written for. */
export const API = "/api/v1";

const MAX_BODY = 20_000;
/** A sleeping free server needs about two minutes at worst to start. */
const TIMEOUT_MS = 150_000;
/** Vercel stops a function after 300 seconds. The browser then connects again by itself. */
const STREAM_MS = 280_000;

export function problem(status: number, code: string, message: string) {
  return NextResponse.json({ error: { code, message } }, { status, headers: { "cache-control": "no-store" } });
}

/**
 * Browsers send cookies along with requests that other websites make, so every change must come from our own pages.
 * Requiring JSON as well keeps out plain HTML forms.
 */
export function refuseOtherSites(request: NextRequest) {
  const from = request.headers.get("sec-fetch-site");
  const origin = request.headers.get("origin");
  const ours = (from === null || from === "same-origin") && hostOf(origin) === request.headers.get("host");
  const json = request.method === "DELETE" || request.headers.get("content-type")?.startsWith("application/json");
  return ours && json ? null : problem(403, "FORBIDDEN", "This request did not come from Tomato Live");
}

function hostOf(origin: string | null) {
  return origin && URL.canParse(origin) ? new URL(origin).host : null;
}

function backendUrl(path: string) {
  const address = process.env.BACKEND_URL ?? "";
  const url = URL.canParse(address) ? new URL(address) : null;
  const local = url?.protocol === "http:" && ["localhost", "127.0.0.1"].includes(url.hostname);
  if (!url || !(url.protocol === "https:" || local)) {
    throw new Error("BACKEND_URL must be an https:// address");
  }
  return url.origin + path;
}

/** Sends the request on to the backend with only the headers it needs. The answer is JSON, a stream or empty. */
export async function forward(request: NextRequest, path: string, token?: string): Promise<Response> {
  let body: string | undefined;
  if (request.method === "POST") {
    if (Number(request.headers.get("content-length")) > MAX_BODY || (body = await request.text()).length > MAX_BODY) {
      return problem(413, "INVALID_REQUEST", "The request is too large");
    }
  }
  const stream = path.endsWith("/track");
  const headers = new Headers({ accept: stream ? "text/event-stream" : "application/json" });
  if (token) headers.set("authorization", `Bearer ${token}`);
  if (body) headers.set("content-type", "application/json");
  const key = request.headers.get("idempotency-key");
  if (key) headers.set("idempotency-key", key);

  let answer: Response;
  try {
    answer = await fetch(backendUrl(path), {
      method: request.method,
      headers,
      body: body || undefined,
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.any([request.signal, AbortSignal.timeout(stream ? STREAM_MS : TIMEOUT_MS)]),
    });
  } catch (error) {
    if (!request.signal.aborted) console.error(`Backend not reached: ${(error as Error).message}`);
    return unavailable();
  }

  const type = answer.headers.get("content-type")?.split(";")[0] ?? "";
  // While the server starts, the hosting service answers with its own HTML page.
  if (type && !type.endsWith("json") && type !== "text/event-stream") {
    await answer.body?.cancel();
    return unavailable();
  }
  const kept = new Headers({ "cache-control": "no-store" });
  for (const name of ["content-type", "x-correlation-id", "retry-after"]) {
    const value = answer.headers.get(name);
    if (value) kept.set(name, value);
  }
  if (stream) kept.set("x-accel-buffering", "no");
  return new Response(answer.body, { status: answer.status, headers: kept });
}

export const unavailable = () =>
  problem(503, "SERVICE_UNAVAILABLE", "The server is not available right now. Please try again in a moment.");

/** Signs in or registers. The browser learns who it is, but never sees the token itself. */
export async function openSession(request: NextRequest, path: string): Promise<Response> {
  const refused = refuseOtherSites(request);
  if (refused) return refused;
  const answer = await forward(request, path);
  if (!answer.ok) return answer;
  const { id, role, token } = await answer.json();
  const session = readSession(token);
  if (!session) {
    console.error("The backend returned a token this app cannot read");
    return unavailable();
  }
  const response = NextResponse.json({ id, role }, { status: answer.status, headers: { "cache-control": "no-store" } });
  setSession(response, token, Math.floor((session.expiresAt - Date.now()) / 1000));
  return response;
}

export function closeSession<T extends NextResponse>(response: T): T {
  setSession(response, "", 0);
  return response;
}

function setSession(response: NextResponse, value: string, maxAge: number) {
  response.cookies.set(SESSION_COOKIE, value, { path: "/", httpOnly: true, secure: true, sameSite: "lax", maxAge });
}
