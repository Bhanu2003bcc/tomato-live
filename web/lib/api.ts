import { useRef, useState, useSyncExternalStore } from "react";
import { leaveTo } from "./leave";

export class ApiError extends Error {
  constructor(readonly status: number, readonly code: string, message: string) {
    super(message);
  }
}

type Options = { method?: "GET" | "POST" | "DELETE"; body?: unknown; key?: string };

/** Talks to this app's own server, which adds the session and asks the backend. */
export async function api<T>(path: string, { body, key, method = body === undefined ? "GET" : "POST" }: Options = {}): Promise<T> {
  const headers: Record<string, string> = {};
  if (method === "POST") headers["content-type"] = "application/json";
  if (key) headers["idempotency-key"] = key;

  let answer: Response;
  try {
    answer = await noticeWhenSlow(fetch(`/api/${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) }));
  } catch {
    throw new ApiError(0, "OFFLINE", "No connection. Check your internet and try again.");
  }
  const text = await answer.text();
  if (answer.ok) return (text ? JSON.parse(text) : undefined) as T;

  const error = problemFrom(answer, text);
  // Signing in answers 401 as well, when the password is wrong.
  if (answer.status === 401 && path !== "session") {
    leaveTo(`/sign-in?next=${encodeURIComponent(window.location.pathname + window.location.search)}`);
  }
  throw error;
}

function problemFrom(answer: Response, text: string) {
  let problem: { code?: string; message?: string; details?: { field: string; message: string }[] } = {};
  try {
    problem = JSON.parse(text).error ?? {};
  } catch {
    // The hosting service can fail before our own code runs. Then there is no JSON to read.
  }
  const code = problem.code ?? "INTERNAL_ERROR";
  if (answer.status >= 500 && answer.status !== 503) {
    const reference = answer.headers.get("x-correlation-id");
    return new ApiError(answer.status, code, `Something went wrong on our side.${reference ? ` Reference: ${reference}` : " Please try again."}`);
  }
  const fields = problem.details?.map(({ field, message }) => `${field} ${message}`).join(", ");
  return new ApiError(answer.status, code, fields ? `Please check: ${fields}` : (problem.message ?? "That did not work. Please try again."));
}

export const messageOf = (error: unknown) => (error instanceof Error ? error.message : "Something went wrong");

/** Runs something the person asked for, once at a time, and keeps the reason if it failed. */
export function useAction<A extends unknown[]>(action: (...args: A) => Promise<unknown>) {
  const busy = useRef(false);
  const [state, setState] = useState<{ pending: boolean; error: string | null }>({ pending: false, error: null });

  async function run(...args: A) {
    if (busy.current) return;
    busy.current = true;
    setState({ pending: true, error: null });
    let error: string | null = null;
    try {
      await action(...args);
    } catch (reason) {
      error = messageOf(reason);
    }
    busy.current = false;
    setState({ pending: false, error });
  }
  return { ...state, run };
}

const SLOW_AFTER_MS = 4000;
let slowRequests = 0;
const listeners = new Set<() => void>();

function changeSlow(by: number) {
  slowRequests += by;
  listeners.forEach((listener) => listener());
}

function noticeWhenSlow<T>(request: Promise<T>): Promise<T> {
  let slow = false;
  const timer = setTimeout(() => {
    slow = true;
    changeSlow(1);
  }, SLOW_AFTER_MS);
  return request.finally(() => {
    clearTimeout(timer);
    if (slow) changeSlow(-1);
  });
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** True while an answer takes so long that the free server is probably just waking up. */
export const useSlowServer = () => useSyncExternalStore(subscribe, () => slowRequests > 0, () => false);
