import { describe, expect, it } from "vitest";
import { isAllowed } from "./allowed";

const id = "3fa85f64-5717-4562-b3fc-2c963f66afa6";

describe("isAllowed", () => {
  it.each([
    ["GET", "restaurants"],
    ["GET", `restaurants/${id}`],
    ["GET", `restaurants/${id}/menu`],
    ["POST", `restaurants/${id}/menu`],
    ["DELETE", `restaurants/${id}/menu/${id}`],
    ["GET", "orders"],
    ["POST", "orders"],
    ["GET", `orders/${id}/details`],
    ["POST", `orders/${id}/status`],
    ["GET", `orders/${id}/track`],
    ["POST", `payments/mock/${id}`],
    ["POST", `riders/${id}/location`],
    ["GET", `riders/${id}/offers`],
    ["GET", `riders/${id}/offers/${id}`],
    ["POST", `riders/${id}/offers/${id}/accept`],
    ["POST", `riders/${id}/offers/${id}/reject`],
    ["POST", "support/ask"],
    ["GET", "support/delays"],
    ["GET", "admin/overview"],
    ["GET", "admin/riders"],
  ])("lets %s %s through", (method, path) => {
    expect(isAllowed(method, path.split("/"))).toBe(true);
  });

  it.each([
    ["the test hook", "POST", "eval/actors"],
    ["the payment webhook", "POST", "payments/webhook"],
    ["sign-in, which has its own route so the token stays on the server", "POST", "auth/login"],
    ["another method", "DELETE", "orders"],
    ["a longer path", "GET", `orders/${id}/details/more`],
    ["something that is not an ID", "GET", "orders/1/details"],
    ["a path that climbs up", "GET", "orders/../../actuator/env"],
    ["an encoded slash inside an ID", "GET", `orders/${id}%2F..%2F..%2Factuator/details`],
    ["an empty path", "GET", ""],
  ])("refuses %s", (_, method, path) => {
    expect(isAllowed(method, path.split("/"))).toBe(false);
  });

  it("refuses an ID with a line break after it", () => {
    expect(isAllowed("GET", ["orders", `${id}\n`, "details"])).toBe(false);
  });
});
