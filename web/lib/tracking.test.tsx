import { act, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { useTracking } from "./tracking";

class FakeEventSource extends EventTarget {
  static opened: FakeEventSource[] = [];
  static readonly CLOSED = 2;
  readyState = 1;
  constructor(readonly url: string) {
    super();
    FakeEventSource.opened.push(this);
  }
  close() { this.readyState = 2; }
  send(name: string, data: object) { this.dispatchEvent(new MessageEvent(name, { data: JSON.stringify(data) })); }
  fail(readyState: number) { this.readyState = readyState; this.dispatchEvent(new Event("error")); }
}
const stream = () => FakeEventSource.opened.at(-1)!;
const place = { lat: 1, lng: 2, recorded_at: "2026-12-25T10:00:00Z", stale: false };
const noEta = { eta_seconds: null, unavailable_reason: "NO_RIDER_ASSIGNED" };

beforeEach(() => {
  FakeEventSource.opened = [];
  vi.stubGlobal("EventSource", FakeEventSource);
  vi.useFakeTimers();
});
afterEach(() => vi.useRealTimers());

it("follows the rider and the estimate, and reports changes of the order", () => {
  const changed = vi.fn();
  const { result } = renderHook(() => useTracking("o-1", true, changed));
  expect(stream().url).toBe("/api/orders/o-1/track");
  expect(result.current).toEqual({ live: false, location: null, eta: null });

  act(() => stream().send("snapshot", { status: "READY", location: null, eta: noEta }));
  expect(result.current).toEqual({ live: true, location: null, eta: noEta });
  expect(changed).toHaveBeenCalledTimes(1);

  // The first position means that a rider has taken the order, so the order's details changed too.
  act(() => stream().send("location", place));
  expect(changed).toHaveBeenCalledTimes(2);
  act(() => stream().send("location", { ...place, lat: 1.1 }));
  expect(changed).toHaveBeenCalledTimes(2);
  act(() => stream().send("eta", { eta_seconds: 420, unavailable_reason: null }));
  expect(result.current).toMatchObject({ location: { lat: 1.1 }, eta: { eta_seconds: 420 } });

  act(() => stream().send("status", { status: "PICKED_UP" }));
  expect(changed).toHaveBeenCalledTimes(3);
});

it("shows a short break in the connection, which the browser repairs itself", () => {
  const { result } = renderHook(() => useTracking("o-1", true, () => {}));
  act(() => stream().send("snapshot", { status: "READY", location: place, eta: noEta }));
  act(() => stream().fail(0));
  expect(result.current.live).toBe(false);
  expect(result.current.location).toEqual(place);
  act(() => vi.advanceTimersByTime(60_000));
  expect(FakeEventSource.opened).toHaveLength(1);
});

it("connects again, more and more slowly, after the server refused", () => {
  renderHook(() => useTracking("o-1", true, () => {}));
  act(() => stream().fail(2));
  act(() => vi.advanceTimersByTime(2000));
  expect(FakeEventSource.opened).toHaveLength(2);
  act(() => stream().fail(2));
  act(() => vi.advanceTimersByTime(2000));
  expect(FakeEventSource.opened).toHaveLength(2);
  act(() => vi.advanceTimersByTime(2000));
  expect(FakeEventSource.opened).toHaveLength(3);
});

it("stops when the order is finished or the page is left", () => {
  const { rerender, unmount } = renderHook(({ on }) => useTracking("o-1", on, () => {}), { initialProps: { on: true } });
  act(() => stream().send("status", { status: "DELIVERED" }));
  expect(stream().readyState).toBe(2);
  rerender({ on: false });
  expect(FakeEventSource.opened).toHaveLength(1);
  rerender({ on: true });
  expect(FakeEventSource.opened).toHaveLength(2);
  unmount();
  expect(stream().readyState).toBe(2);
});
