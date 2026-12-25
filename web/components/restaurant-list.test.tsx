import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { api, ApiError } from "@/lib/api";
import { fakeServer, ID, show } from "@/test/screen";
import { RestaurantList } from "./restaurant-list";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));
vi.mock("./place-picker", () => ({ PlacePicker: () => null }));

const spice = { id: ID, name: "Spice Kitchen", location: { lat: 1, lng: 2 }, distance_meters: 850 };
const lastRequest = () => vi.mocked(api).mock.lastCall![0];

beforeEach(() => localStorage.clear());

it("lists restaurants with their distance and leads to the menu", async () => {
  localStorage.setItem("tomato.place", '{"lat":12.91234,"lng":77.61234}');
  fakeServer(api, { restaurants: { restaurants: [spice] } });
  show(<RestaurantList />);

  const link = await screen.findByRole("link", { name: /Spice Kitchen/ });
  expect(link).toHaveAttribute("href", `/restaurants/${ID}`);
  expect(link).toHaveTextContent("850 m");
  // About a hundred metres are exact enough here, so small moves of the map do not ask the server again.
  expect(lastRequest()).toBe("restaurants?lat=12.912&lng=77.612");
});

it("searches by name after a short pause in typing", async () => {
  fakeServer(api, { restaurants: (path: string) => ({ restaurants: path.includes("q=") ? [] : [spice] }) });
  show(<RestaurantList />);
  await screen.findByText("Spice Kitchen");
  await userEvent.type(screen.getByRole("searchbox", { name: "Search restaurants" }), "dosa & co");

  expect(await screen.findByText("No restaurant has “dosa & co” in its name.")).toBeInTheDocument();
  expect(lastRequest()).toBe("restaurants?q=dosa+%26+co");
  expect(vi.mocked(api).mock.calls.length).toBeLessThan(5);
});

it("says so when there is no restaurant yet", async () => {
  fakeServer(api, { restaurants: { restaurants: [] } });
  show(<RestaurantList />);
  expect(await screen.findByText("No restaurant has opened here yet.")).toBeInTheDocument();
});

it("shows an error with a way to try again", async () => {
  let fails = true;
  fakeServer(api, { restaurants: () => (fails ? new ApiError(400, "X", "The server is not available") : { restaurants: [spice] }) });
  show(<RestaurantList />);
  expect(await screen.findByRole("alert")).toHaveTextContent("The server is not available");
  fails = false;
  await userEvent.click(screen.getByRole("button", { name: "Try again" }));
  expect(await screen.findByText("Spice Kitchen")).toBeInTheDocument();
});
