import { act, renderHook } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api, ApiError, useAction, useSlowServer } from "./api";
import { leaveTo } from "./leave";

vi.mock("./leave", () => ({ leaveTo: vi.fn() }));
const server = vi.fn<typeof fetch>();

beforeEach(() => {
  vi.mocked(leaveTo).mockReset();
  server.mockReset();
  vi.stubGlobal("fetch", server);
});

const refuse = (status: number, code: string, message: string) =>
  server.mockResolvedValue(
    Response.json({ error: { code, message }, correlation_id: "c-1" }, { status, headers: { "x-correlation-id": "c-1" } }),
  );

describe("api", () => {
  it("reads JSON", async () => {
    server.mockResolvedValue(Response.json({ orders: [] }));
    expect(await api("orders")).toEqual({ orders: [] });
    expect(server).toHaveBeenCalledWith("/api/orders", expect.objectContaining({ method: "GET", body: undefined }));
  });

  it("sends JSON with the key that makes repeating it harmless", async () => {
    server.mockResolvedValue(Response.json({ id: 1 }, { status: 201 }));
    await api("orders", { body: { a: 1 }, key: "key-1" });
    const init = server.mock.calls[0]![1]!;
    expect(init).toMatchObject({ method: "POST", body: '{"a":1}' });
    expect(init.headers).toEqual({ "content-type": "application/json", "idempotency-key": "key-1" });
  });

  it("returns nothing for an empty answer", async () => {
    server.mockResolvedValue(new Response("", { status: 202 }));
    expect(await api("payments/mock/1", { body: {} })).toBeUndefined();
  });

  it("passes on what the server says went wrong", async () => {
    refuse(409, "PAYMENT_REQUIRED", "The order is not paid yet");
    await expect(api("orders/1/status", { body: {} })).rejects.toMatchObject({
      status: 409, code: "PAYMENT_REQUIRED", message: "The order is not paid yet",
    });
  });

  it("names the fields that are wrong", async () => {
    const details = [{ field: "price", message: "must be greater than 0" }];
    server.mockResolvedValue(Response.json({ error: { code: "INVALID_REQUEST", message: "Invalid", details } }, { status: 400 }));
    await expect(api("orders", { body: {} })).rejects.toThrow("Please check: price must be greater than 0");
  });

  it("gives a number to quote when the server itself failed", async () => {
    refuse(500, "INTERNAL_ERROR", "Unexpected error");
    await expect(api("orders")).rejects.toThrow("Something went wrong on our side. Reference: c-1");
  });

  it("explains a lost connection", async () => {
    server.mockRejectedValue(new TypeError("Failed to fetch"));
    await expect(api("orders")).rejects.toThrow("No connection. Check your internet and try again.");
  });

  it("goes to the sign-in page when the session has ended", async () => {
    refuse(401, "UNAUTHENTICATED", "Please sign in");
    window.history.replaceState(null, "", "/orders?x=1");
    await expect(api("orders")).rejects.toBeInstanceOf(ApiError);
    expect(leaveTo).toHaveBeenCalledWith("/sign-in?next=%2Forders%3Fx%3D1");
  });

  it("stays on the sign-in page when the password is wrong", async () => {
    refuse(401, "UNAUTHENTICATED", "Invalid email or password");
    await expect(api("session", { body: {} })).rejects.toThrow("Invalid email or password");
    expect(leaveTo).not.toHaveBeenCalled();
  });
});

describe("useAction", () => {
  it("shows that it is busy, ignores a second click, and reports the error", async () => {
    let fail!: (error: Error) => void;
    const action = vi.fn(() => new Promise<void>((_, reject) => { fail = reject; }));
    const { result } = renderHook(() => useAction(action));

    act(() => { void result.current.run(); void result.current.run(); });
    expect(result.current.pending).toBe(true);
    expect(action).toHaveBeenCalledTimes(1);

    await act(async () => fail(new Error("Too late")));
    expect(result.current).toMatchObject({ pending: false, error: "Too late" });
  });
});

describe("useSlowServer", () => {
  it("is true only while an answer takes unusually long", async () => {
    vi.useFakeTimers();
    try {
      let answer!: (response: Response) => void;
      server.mockReturnValue(new Promise((resolve) => { answer = resolve; }));
      const { result } = renderHook(() => useSlowServer());
      let request!: Promise<unknown>;

      act(() => { request = api("orders"); });
      act(() => { vi.advanceTimersByTime(3900); });
      expect(result.current).toBe(false);
      act(() => { vi.advanceTimersByTime(200); });
      expect(result.current).toBe(true);
      await act(async () => { answer(Response.json({})); await request; });
      expect(result.current).toBe(false);
    } finally {
      vi.useRealTimers();
    }
  });
});
