import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api, ApiError } from "@/lib/api";
import { useShift } from "@/lib/shift";
import type { Order } from "@/lib/types";
import { fakeServer, ID, order, show } from "@/test/screen";
import { RiderDesk } from "./rider-desk";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));
vi.mock("@/lib/shift", () => ({ useShift: vi.fn() }));
vi.mock("./map", () => ({ PlacesMap: ({ pins }: { pins: { name: string }[] }) => <p>Map: {pins.map((pin) => pin.name).join(", ")}</p> }));
vi.mock("./place-picker", () => ({ PlacePicker: () => <p>Picker</p> }));

const offer = {
  offer_id: "f-1", order_id: order().id, restaurant: order().restaurant, delivery_location: order().delivery_location,
  pickup_distance_meters: 1240, item_count: 3, seconds_left: 24,
};
let offers: object[];
let orders: Order[];

function open(answers: Record<string, unknown> = {}) {
  fakeServer(api, {
    [`riders/${ID}/offers/f-1`]: () => offer,
    [`riders/${ID}/offers`]: () => ({ offers }),
    orders: () => ({ orders, next: null }),
    ...answers,
  });
  show(<RiderDesk />, "RIDER");
}

beforeEach(() => {
  localStorage.clear();
  localStorage.setItem("tomato.online", "true");
  offers = [];
  orders = [];
  vi.mocked(useShift).mockReturnValue({ place: { lat: 12.9, lng: 77.6 }, problem: null });
});

describe("shift", () => {
  it("starts and ends with one switch", async () => {
    localStorage.clear();
    open();
    const online = screen.getByRole("switch", { name: "Take deliveries" });
    expect(online).toHaveAttribute("aria-checked", "false");
    expect(vi.mocked(useShift).mock.lastCall![1]).toMatchObject({ online: false });
    expect(api).not.toHaveBeenCalledWith(`riders/${ID}/offers`);

    await userEvent.click(online);
    expect(online).toHaveAttribute("aria-checked", "true");
    expect(vi.mocked(useShift).mock.lastCall![1]).toMatchObject({ online: true, busy: false });
    expect(await screen.findByText(/New offers appear here/)).toBeInTheDocument();
  });

  it("says when the position does not arrive", async () => {
    vi.mocked(useShift).mockReturnValue({ place: null, problem: "Your position is not available" });
    open();
    expect(await screen.findByText("Your position is not available")).toBeInTheDocument();
  });

  it("can set the position by hand for trying things out", async () => {
    open();
    await userEvent.click(screen.getByRole("checkbox", { name: /Set my position on the map/ }));
    expect(screen.getByText("Picker")).toBeInTheDocument();
  });
});

describe("offers", () => {
  it("shows where an offer leads and how long it lasts, and accepts it", async () => {
    offers = [{ offer_id: "f-1", order_id: offer.order_id }];
    open({
      [`riders/${ID}/offers/f-1/accept`]: () => { offers = []; orders = [order({ status: "READY", rider_name: "Ravi" })]; },
    });
    const card = (await screen.findByText("Spice Kitchen")).closest("li")!;
    expect(card).toHaveTextContent("1.2 km to the restaurant");
    expect(card).toHaveTextContent("3 dishes");
    expect(screen.getByRole("timer")).toHaveTextContent("24 s left");
    // Screen readers announce a new offer, but not every second of it.
    expect(screen.getByRole("timer")).toHaveAttribute("aria-live", "off");

    await userEvent.click(screen.getByRole("button", { name: "Accept" }));
    expect(api).toHaveBeenCalledWith(`riders/${ID}/offers/f-1/accept`, { method: "POST" });
    expect(await screen.findByRole("button", { name: "I have the food" })).toBeInTheDocument();
  });

  it("declines", async () => {
    offers = [{ offer_id: "f-1", order_id: offer.order_id }];
    open({ [`riders/${ID}/offers/f-1/reject`]: () => { offers = []; } });
    await userEvent.click(await screen.findByRole("button", { name: "Decline" }));
    expect(api).toHaveBeenCalledWith(`riders/${ID}/offers/f-1/reject`, { method: "POST" });
    await waitFor(() => expect(screen.queryByRole("button", { name: "Decline" })).toBeNull());
  });

  it("explains when an offer was too late", async () => {
    offers = [{ offer_id: "f-1", order_id: offer.order_id }];
    open({
      [`riders/${ID}/offers/f-1/accept`]: () => { offers = []; return new ApiError(409, "OFFER_UNAVAILABLE", "The offer has expired"); },
    });
    await userEvent.click(await screen.findByRole("button", { name: "Accept" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("The offer has expired");
  });
});

describe("deliveries", () => {
  it("leads through pickup and hand-over", async () => {
    orders = [order({ status: "READY", rider_name: "Ravi" })];
    open({ [`orders/${order().id}/status`]: () => { orders = [order({ status: "PICKED_UP", rider_name: "Ravi" })]; } });
    expect(await screen.findByRole("heading", { name: "Pick up at Spice Kitchen" })).toBeInTheDocument();
    expect(screen.getByText("Map: Spice Kitchen, Asha, You")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open route" })).toHaveAttribute(
      "href", "https://www.google.com/maps/dir/?api=1&destination=12.9,77.6",
    );
    expect(vi.mocked(useShift).mock.lastCall![1]).toMatchObject({ busy: true });

    await userEvent.click(screen.getByRole("button", { name: "I have the food" }));
    expect(api).toHaveBeenCalledWith(`orders/${order().id}/status`, { body: { status: "PICKED_UP" } });
    expect(await screen.findByRole("heading", { name: "Bring it to Asha" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open route" })).toHaveAttribute(
      "href", "https://www.google.com/maps/dir/?api=1&destination=12.95,77.62",
    );
    await userEvent.click(screen.getByRole("button", { name: "Delivered" }));
    expect(api).toHaveBeenCalledWith(`orders/${order().id}/status`, { body: { status: "DELIVERED" } });
  });
});
