import { act, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { api } from "./api";
import { useShift } from "./shift";

vi.mock("./api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));

const gps = { watchPosition: vi.fn(), clearWatch: vi.fn() };
const moveTo = (latitude: number, longitude: number) =>
  act(async () => gps.watchPosition.mock.lastCall![0]({ coords: { latitude, longitude } }));
const pass = (ms: number) => act(() => vi.advanceTimersByTimeAsync(ms));
type Shift = Parameters<typeof useShift>[1];
const start = (shift: Partial<Shift> = {}) =>
  renderHook((changes: Partial<Shift>) => useShift("r-1", { online: true, byHand: null, busy: false, ...shift, ...changes }), { initialProps: {} });

beforeEach(() => {
  vi.useFakeTimers();
  vi.mocked(api).mockReset();
  vi.mocked(api).mockResolvedValue(undefined);
  gps.watchPosition.mockReset().mockReturnValue(7);
  gps.clearWatch.mockReset();
  vi.stubGlobal("navigator", { ...navigator, geolocation: gps });
});
afterEach(() => vi.useRealTimers());

it("sends the newest position at once and then every 15 seconds", async () => {
  const { result } = start();
  expect(api).not.toHaveBeenCalled();
  await moveTo(12.3456789, 77.1);
  expect(result.current.place).toEqual({ lat: 12.34568, lng: 77.1 });
  expect(api).toHaveBeenCalledWith("riders/r-1/location", { body: { lat: 12.34568, lng: 77.1 } });

  await moveTo(12.4, 77.2);
  expect(api).toHaveBeenCalledTimes(1);
  await pass(15_000);
  expect(vi.mocked(api).mock.lastCall![1]).toEqual({ body: { lat: 12.4, lng: 77.2 } });
});

it("sends every 5 seconds during a delivery, because the customer is watching", async () => {
  start({ busy: true });
  await moveTo(1, 2);
  await pass(10_000);
  expect(api).toHaveBeenCalledTimes(3);
});

it("does not pile up requests while the connection is slow", async () => {
  vi.mocked(api).mockReturnValue(new Promise(() => {}));
  start({ busy: true });
  await moveTo(1, 2);
  await pass(30_000);
  expect(api).toHaveBeenCalledTimes(1);
});

it("uses the position set by hand instead of the device's", async () => {
  const { result } = start({ byHand: { lat: 5, lng: 6 } });
  await pass(0);
  expect(gps.watchPosition).not.toHaveBeenCalled();
  expect(result.current.place).toEqual({ lat: 5, lng: 6 });
  expect(api).toHaveBeenCalledWith("riders/r-1/location", { body: { lat: 5, lng: 6 } });
});

it("stops when the rider goes offline", async () => {
  const { rerender } = start();
  await moveTo(1, 2);
  rerender({ online: false });
  await pass(60_000);
  expect(api).toHaveBeenCalledTimes(1);
  expect(gps.clearWatch).toHaveBeenCalledWith(7);
});

it("says when the position is missing or cannot be sent, until it works again", async () => {
  const { result } = start();
  await act(async () => gps.watchPosition.mock.lastCall![1]({ code: 1 }));
  expect(result.current.problem).toMatch(/not available/);

  vi.mocked(api).mockRejectedValueOnce(new Error("No connection"));
  await moveTo(1, 2);
  expect(result.current.problem).toBe("Your position was not sent. No connection");
  await pass(15_000);
  expect(result.current.problem).toBeNull();
});
