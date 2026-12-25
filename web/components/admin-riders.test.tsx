import { screen, within } from "@testing-library/react";
import { expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { fakeServer, show } from "@/test/screen";
import { AdminRiders } from "./admin-riders";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));
vi.mock("./map", () => ({ PlacesMap: ({ pins }: { pins: { name: string }[] }) => <p>Map: {pins.map((pin) => pin.name).join(", ")}</p> }));

const ravi = { id: "1", name: "Ravi", online: true, last_seen_at: "2026-12-25T10:00:00Z", location: { lat: 1, lng: 2 }, active: 1, reserved: 1, capacity: 2 };

it("shows who is on shift, where, and how busy", async () => {
  fakeServer(api, { "admin/riders": { riders: [ravi, { ...ravi, id: "2", name: "Sana", online: false, active: 0, reserved: 0 }] } });
  show(<AdminRiders />, "ADMIN");
  expect(await screen.findByText("Map: Ravi, Sana")).toBeInTheDocument();
  const [, first, second] = within(screen.getByRole("table")).getAllByRole("row");
  expect(first).toHaveTextContent("RaviOnline");
  expect(first).toHaveTextContent("1 of 2");
  expect(second).toHaveTextContent("SanaSilent since");
});

it("says so when nobody works", async () => {
  fakeServer(api, { "admin/riders": { riders: [] } });
  show(<AdminRiders />, "ADMIN");
  expect(await screen.findByText("No rider has been online in the last 10 minutes.")).toBeInTheDocument();
});
