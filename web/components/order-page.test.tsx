import { act, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api, ApiError } from "@/lib/api";
import { useTracking, type Tracking } from "@/lib/tracking";
import type { Order } from "@/lib/types";
import { fakeServer, order, show } from "@/test/screen";
import { OrderPage } from "./order-page";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));
vi.mock("@/lib/tracking", () => ({ useTracking: vi.fn() }));
vi.mock("./map", () => ({
  PlacesMap: ({ pins }: { pins: { name: string }[] }) => <p>Map: {pins.map((pin) => pin.name).join(", ")}</p>,
}));

const id = order().id;
const silent: Tracking = { live: true, location: null, eta: null };
let current: Order;

beforeEach(() => {
  vi.mocked(useTracking).mockReturnValue(silent);
});

function open(changes: Partial<Order>, answers: Record<string, unknown> = {}) {
  current = order(changes);
  fakeServer(api, { [`orders/${id}/details`]: () => current, ...answers });
  return show(<OrderPage id={id} />);
}

describe("what is happening now", () => {
  it.each([
    [{ status: "PLACED", payment_status: "PENDING" }, "Pay to send your order to Spice Kitchen"],
    [{ status: "PLACED" }, "Waiting for Spice Kitchen to accept"],
    [{ status: "ACCEPTED" }, "Spice Kitchen is cooking"],
    [{ status: "READY" }, "Your food is ready. We are looking for a rider"],
    [{ status: "READY", rider_name: "Ravi" }, "Ravi is going to the restaurant"],
    [{ status: "PICKED_UP", rider_name: "Ravi" }, "Ravi is bringing your food"],
    [{ status: "DELIVERED", rider_name: "Ravi" }, "Delivered. Enjoy your meal"],
    [{ status: "CANCELLED", payment_status: "PENDING" }, "This order was cancelled"],
  ] as [Partial<Order>, string][])("%o", async (changes, headline) => {
    open(changes);
    expect(await screen.findByRole("heading", { level: 1 })).toHaveTextContent(headline);
  });

  it("shows dishes and total", async () => {
    open({});
    const summary = await screen.findByRole("region", { name: "Your order" });
    expect(summary).toHaveTextContent("2 × Paneer Wrap₹300.00");
    expect(summary).toHaveTextContent("Total₹380.00");
  });
});

describe("paying", () => {
  it("pays the order and waits until the payment has arrived", async () => {
    open({ payment_status: "PENDING" }, {
      [`payments/mock/${id}`]: () => { current = order({ payment_status: "SUCCEEDED" }); },
    });
    await userEvent.click(await screen.findByRole("button", { name: "Pay ₹380.00" }));
    expect(api).toHaveBeenCalledWith(`payments/mock/${id}`, { body: { succeed: true } });
    await waitFor(() => expect(screen.queryByRole("button", { name: /^Pay/ })).toBeNull());
    expect(screen.getByRole("heading", { level: 1 })).toHaveTextContent("Waiting for Spice Kitchen to accept");
  });

  it("says plainly that no real money moves", async () => {
    open({ payment_status: "PENDING" });
    expect(await screen.findByText("This is a demo. No real money is taken.")).toBeInTheDocument();
  });

  it("explains when the server does not take test payments", async () => {
    open({ payment_status: "PENDING" }, { [`payments/mock/${id}`]: new ApiError(404, "NOT_FOUND", "Not found") });
    await userEvent.click(await screen.findByRole("button", { name: "Pay ₹380.00" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Payments are switched off on this server.");
  });

  it("offers to pay again after a failed payment", async () => {
    open({ payment_status: "FAILED" });
    expect(await screen.findByText("The last payment failed. Please try again.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Pay ₹380.00" })).toBeEnabled();
  });
});

describe("following", () => {
  const location = { lat: 12.91, lng: 77.61, recorded_at: "2026-12-25T10:20:00Z", stale: false };

  it("shows the rider and the estimated time", async () => {
    vi.mocked(useTracking).mockReturnValue({ live: true, location, eta: { eta_seconds: 400, unavailable_reason: null } });
    open({ status: "PICKED_UP", rider_name: "Ravi" });
    expect(await screen.findByText("Map: Spice Kitchen, You, Ravi")).toBeInTheDocument();
    expect(screen.getByText("About 7 min")).toBeInTheDocument();
  });

  it("says when the position is old", async () => {
    vi.mocked(useTracking).mockReturnValue({
      live: true, location: { ...location, stale: true }, eta: { eta_seconds: null, unavailable_reason: "RIDER_LOCATION_STALE" },
    });
    open({ status: "PICKED_UP", rider_name: "Ravi" });
    expect(await screen.findByText(/^Last seen at/)).toBeInTheDocument();
  });

  it("follows only orders that are under way, and loads the order again when it changes", async () => {
    open({ status: "DELIVERED" });
    await screen.findByRole("heading", { level: 1 });
    expect(vi.mocked(useTracking).mock.lastCall!.slice(0, 2)).toEqual([id, false]);
    expect(screen.queryByText(/^Map/)).toBeNull();

    current = order({ status: "CANCELLED" });
    await act(async () => vi.mocked(useTracking).mock.lastCall![2]());
    expect(await screen.findByText("This order was cancelled")).toBeInTheDocument();
  });
});

describe("cancelling", () => {
  it("asks first", async () => {
    open({ status: "PLACED" }, { [`orders/${id}/status`]: () => { current = order({ status: "CANCELLED" }); } });
    await userEvent.click(await screen.findByRole("button", { name: "Cancel order" }));
    const dialog = screen.getByRole("dialog", { name: "Cancel this order?" });
    expect(api).not.toHaveBeenCalledWith(`orders/${id}/status`, expect.anything());

    await userEvent.click(within(dialog).getByRole("button", { name: "Yes, cancel it" }));
    expect(api).toHaveBeenCalledWith(`orders/${id}/status`, { body: { status: "CANCELLED" } });
    expect(await screen.findByText("This order was cancelled")).toBeInTheDocument();
  });

  it("is not offered once the restaurant has accepted", async () => {
    open({ status: "ACCEPTED" });
    await screen.findByRole("heading", { level: 1 });
    expect(screen.queryByRole("button", { name: "Cancel order" })).toBeNull();
  });
});

describe("help", () => {
  it("answers questions about this order and says who wrote the answer", async () => {
    open({ status: "ACCEPTED" }, { "support/ask": { answer: "It is being <b>cooked</b>.", answered_by: "AI", status: "ACCEPTED" } });
    await userEvent.click(await screen.findByRole("button", { name: "Where is my order?" }));
    expect(api).toHaveBeenCalledWith("support/ask", { body: { order_id: id, question: "Where is my order?" } });
    expect(await screen.findByText("It is being <b>cooked</b>.")).toBeInTheDocument();
    expect(screen.getByText("Written by AI from your order's data")).toBeInTheDocument();
  });

  it("takes own questions", async () => {
    open({}, { "support/ask": { answer: "Yes.", answered_by: "TEMPLATE", status: "PLACED" } });
    const input = await screen.findByLabelText("Your question");
    await userEvent.type(input, "Can I cancel?{Enter}");
    expect(api).toHaveBeenCalledWith("support/ask", { body: { order_id: id, question: "Can I cancel?" } });
    expect(await screen.findByText("Yes.")).toBeInTheDocument();
    expect(input).toHaveValue("");
  });
});
