import { NextRequest } from "next/server";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { DELETE as forwardDelete, GET as forwardGet, POST as forwardPost } from "@/app/api/[...path]/route";
import { POST as register } from "@/app/api/account/route";
import { DELETE as signOut, POST as signIn } from "@/app/api/session/route";
import { GET as wake } from "@/app/api/wake/route";
import { tokenFor } from "@/test/tokens";

const id = "3fa85f64-5717-4562-b3fc-2c963f66afa6";
const token = tokenFor("CUSTOMER");
const backend = vi.fn<typeof fetch>();

beforeEach(() => {
  backend.mockReset();
  backend.mockImplementation(async () => Response.json({ ok: true }));
  vi.stubGlobal("fetch", backend);
  vi.stubEnv("BACKEND_URL", "https://backend.example");
});

type Options = { method?: string; body?: unknown; headers?: Record<string, string>; signedIn?: boolean };

function request(path: string, { method = "GET", body, headers = {}, signedIn = true }: Options = {}) {
  return new NextRequest(`https://app.example/api/${path}`, {
    method,
    body: body === undefined ? undefined : typeof body === "string" ? body : JSON.stringify(body),
    headers: {
      host: "app.example",
      ...(method === "GET" ? {} : { origin: "https://app.example", "content-type": "application/json" }),
      ...(signedIn ? { cookie: `__Host-session=${token}` } : {}),
      ...headers,
    },
  });
}

const params = (path: string) => ({ params: Promise.resolve({ path: path.split("?")[0]!.split("/") }) });
const call = (path: string, options?: Options) => {
  const handler = { GET: forwardGet, POST: forwardPost, DELETE: forwardDelete }[options?.method ?? "GET"]!;
  return handler(request(path, options), params(path));
};
const sent = () => {
  const [url, init] = backend.mock.calls[0]!;
  return { url: String(url), init: init!, headers: new Headers(init!.headers) };
};
const errorCode = async (response: Response) => (await response.json()).error.code;

describe("forwarding to the backend", () => {
  it("adds the token from the cookie and keeps the query", async () => {
    const response = await call("orders?status=PLACED&limit=5");

    expect(sent().url).toBe("https://backend.example/api/v1/orders?status=PLACED&limit=5");
    expect(sent().headers.get("authorization")).toBe(`Bearer ${token}`);
    expect(await response.json()).toEqual({ ok: true });
    expect(response.headers.get("cache-control")).toBe("no-store");
  });

  it("passes on only the headers the backend needs", async () => {
    await call("orders", {
      method: "POST",
      body: { a: 1 },
      headers: { "idempotency-key": "key-1", authorization: "Bearer stolen", "x-forwarded-for": "1.2.3.4" },
    });

    expect([...sent().headers.keys()].sort()).toEqual(["accept", "authorization", "content-type", "idempotency-key"]);
    expect(sent().headers.get("authorization")).toBe(`Bearer ${token}`);
    expect(sent().headers.get("idempotency-key")).toBe("key-1");
    expect(sent().init.body).toBe('{"a":1}');
    expect(sent().init.redirect).toBe("error");
  });

  it("returns the backend's status, body and correlation ID, but none of its other headers", async () => {
    backend.mockResolvedValue(
      Response.json({ error: { code: "CONFLICT" } }, {
        status: 409,
        headers: { "x-correlation-id": "c-1", "set-cookie": "a=b", server: "tomcat" },
      }),
    );
    const response = await call(`orders/${id}/status`, { method: "POST", body: { status: "CANCELLED" } });

    expect(response.status).toBe(409);
    expect(await errorCode(response)).toBe("CONFLICT");
    expect(response.headers.get("x-correlation-id")).toBe("c-1");
    expect(response.headers.get("set-cookie")).toBeNull();
    expect(response.headers.get("server")).toBeNull();
  });

  it("answers 204 without a body", async () => {
    backend.mockResolvedValue(new Response(null, { status: 204 }));
    const response = await call(`restaurants/${id}/menu/${id}`, { method: "DELETE" });

    expect(response.status).toBe(204);
  });

  it("hides paths that are not on the list", async () => {
    const response = await call("eval/actors", { method: "POST", body: {} });

    expect(response.status).toBe(404);
    expect(backend).not.toHaveBeenCalled();
  });

  it("asks people without a session to sign in, without calling the backend", async () => {
    const response = await call("orders", { signedIn: false });

    expect(response.status).toBe(401);
    expect(await errorCode(response)).toBe("UNAUTHENTICATED");
    expect(backend).not.toHaveBeenCalled();
  });

  it("removes the cookie when the backend no longer accepts the token", async () => {
    backend.mockResolvedValue(Response.json({ error: { code: "UNAUTHENTICATED" } }, { status: 401 }));
    const response = await call("orders");

    expect(response.status).toBe(401);
    expect(response.headers.get("set-cookie")).toMatch(/^__Host-session=;.*Max-Age=0/i);
  });

  it("says so when the backend cannot be reached, without internal details", async () => {
    backend.mockRejectedValue(new TypeError("connect ECONNREFUSED 10.0.0.1:8080"));
    const response = await call("orders");

    expect(response.status).toBe(503);
    expect(await response.text()).not.toContain("10.0.0.1");
  });

  it("keeps an empty answer empty", async () => {
    backend.mockResolvedValue(new Response("", { status: 202, headers: { "content-type": "" } }));
    const response = await call(`payments/mock/${id}`, { method: "POST", body: { succeed: true } });

    expect(response.status).toBe(202);
    expect(await response.text()).toBe("");
  });

  it.each([200, 502])("replaces a page of the hosting service (status %i) by our own error", async (status) => {
    backend.mockResolvedValue(
      new Response("<html>Service waking up</html>", { status, headers: { "content-type": "text/html" } }),
    );
    const response = await call("orders");

    expect(response.status).toBe(503);
    expect(await errorCode(response)).toBe("SERVICE_UNAVAILABLE");
  });

  it("refuses large bodies", async () => {
    const response = await call("orders", { method: "POST", body: "x".repeat(20_001) });

    expect(response.status).toBe(413);
    expect(backend).not.toHaveBeenCalled();
  });

  it("streams live tracking and stops the backend's stream when the page is closed", async () => {
    backend.mockImplementation(async () =>
      new Response(new Blob(["event:snapshot\ndata:{}\n\n"]).stream(), {
        headers: { "content-type": "text/event-stream" },
      }),
    );
    const page = new AbortController();
    const path = `orders/${id}/track`;
    const response = await forwardGet(
      new NextRequest(`https://app.example/api/${path}`, {
        headers: { cookie: `__Host-session=${token}`, accept: "text/event-stream" },
        signal: page.signal,
      }),
      params(path),
    );

    expect(response.headers.get("content-type")).toBe("text/event-stream");
    expect(response.headers.get("x-accel-buffering")).toBe("no");
    expect(await response.text()).toContain("event:snapshot");
    expect(sent().init.signal!.aborted).toBe(false);
    page.abort();
    expect(sent().init.signal!.aborted).toBe(true);
  });
});

describe("requests from other websites", () => {
  const change = (headers: Record<string, string>) =>
    call(`orders/${id}/status`, { method: "POST", body: { status: "CANCELLED" }, headers });

  it.each([
    ["another origin", { origin: "https://evil.example" }],
    ["an origin that hides itself", { origin: "null" }],
    ["a cross-site request", { "sec-fetch-site": "cross-site" }],
    ["a neighbouring subdomain", { "sec-fetch-site": "same-site" }],
    ["no origin at all", { origin: "" }],
    ["a form", { "content-type": "text/plain" }],
  ])("are refused: %s", async (_, headers) => {
    const response = await change(headers);

    expect(response.status).toBe(403);
    expect(backend).not.toHaveBeenCalled();
  });

  it("does not refuse our own pages", async () => {
    expect((await change({ "sec-fetch-site": "same-origin" })).status).toBe(200);
  });

  it("cannot sign anyone in or out, or create accounts", async () => {
    const headers = { origin: "https://evil.example" };

    expect((await signIn(request("session", { method: "POST", body: {}, headers }))).status).toBe(403);
    expect((await signOut(request("session", { method: "DELETE", headers }))).status).toBe(403);
    expect((await register(request("account", { method: "POST", body: {}, headers }))).status).toBe(403);
    expect(backend).not.toHaveBeenCalled();
  });
});

describe("signing in", () => {
  const credentials = { email: "asha@example.com", password: "a-long-password" };

  it("keeps the token in a cookie that page scripts cannot read", async () => {
    backend.mockResolvedValue(Response.json({ id, role: "CUSTOMER", token }));
    const response = await signIn(request("session", { method: "POST", body: credentials, signedIn: false }));

    expect(sent().url).toBe("https://backend.example/api/v1/auth/login");
    expect(sent().headers.get("authorization")).toBeNull();
    expect(await response.json()).toEqual({ id, role: "CUSTOMER" });
    const cookie = response.headers.get("set-cookie")!;
    expect(cookie).toContain(`__Host-session=${token}`);
    for (const attribute of ["Path=/", "HttpOnly", "Secure", "SameSite=lax"]) {
      expect(cookie.toLowerCase()).toContain(attribute.toLowerCase());
    }
    const seconds = Number(/Max-Age=(\d+)/i.exec(cookie)![1]);
    expect(seconds).toBeGreaterThan(3500);
    expect(seconds).toBeLessThanOrEqual(3600);
  });

  it("passes on a refusal without setting a cookie", async () => {
    backend.mockResolvedValue(
      Response.json({ error: { code: "UNAUTHENTICATED", message: "Invalid email or password" } }, { status: 401 }),
    );
    const response = await signIn(request("session", { method: "POST", body: credentials, signedIn: false }));

    expect(response.status).toBe(401);
    expect(await errorCode(response)).toBe("UNAUTHENTICATED");
    expect(response.headers.get("set-cookie")).toBeNull();
  });

  it("signs new accounts in at once", async () => {
    backend.mockResolvedValue(Response.json({ id, role: "RIDER", token: tokenFor("RIDER") }, { status: 201 }));
    const response = await register(request("account", { method: "POST", body: credentials, signedIn: false }));

    expect(sent().url).toBe("https://backend.example/api/v1/auth/register");
    expect(response.status).toBe(201);
    expect(await response.json()).toEqual({ id, role: "RIDER" });
    expect(response.headers.get("set-cookie")).toContain("__Host-session=");
  });

  it("does not trust an unreadable token", async () => {
    backend.mockResolvedValue(Response.json({ id, role: "RIDER", token: "nonsense" }));
    const response = await signIn(request("session", { method: "POST", body: credentials, signedIn: false }));

    expect(response.status).toBe(503);
    expect(response.headers.get("set-cookie")).toBeNull();
  });

  it("signs out by removing the cookie", async () => {
    const response = await signOut(request("session", { method: "DELETE" }));

    expect(response.status).toBe(204);
    expect(response.headers.get("set-cookie")).toMatch(/^__Host-session=;.*Max-Age=0/i);
  });
});

describe("waking the server", () => {
  it("tells whether the backend is up", async () => {
    expect(await (await wake(request("wake"))).json()).toEqual({ awake: true });
    expect(sent().url).toBe("https://backend.example/actuator/health");

    const answer = Response.json({ status: "UP" });
    backend.mockResolvedValue(answer);
    await wake(request("wake"));
    expect(await answer.body!.getReader().read()).toEqual({ done: true, value: undefined });

    backend.mockResolvedValue(new Response("waking", { status: 502 }));
    expect(await (await wake(request("wake"))).json()).toEqual({ awake: false });

    backend.mockRejectedValue(new TypeError("no connection"));
    expect(await (await wake(request("wake"))).json()).toEqual({ awake: false });
  });
});

describe("the backend address", () => {
  it.each(["", "http://backend.example", "ftp://backend.example", "backend.example"])("refuses %j", async (address) => {
    vi.stubEnv("BACKEND_URL", address);
    const log = vi.spyOn(console, "error").mockImplementation(() => {});
    const response = await call("orders");

    expect(response.status).toBe(503);
    expect(backend).not.toHaveBeenCalled();
    expect(log.mock.calls.join()).toContain("BACKEND_URL");
  });

  it("may be plain HTTP on this computer", async () => {
    vi.stubEnv("BACKEND_URL", "http://localhost:8080/");
    await call("orders");

    expect(sent().url).toBe("http://localhost:8080/api/v1/orders");
  });
});
