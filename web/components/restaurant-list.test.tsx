import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { api, ApiError } from "@/lib/api";
import { fakeServer, ID, show } from "@/test/screen";
import { RestaurantList } from "./restaurant-list";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));
vi.mock("next/navigation", () => ({ useSearchParams: () => new URLSearchParams(window.location.search) }));
vi.mock("./place-picker", () => ({ PlacePicker: () => null }));

const spice = { id: ID, name: "Spice Kitchen", location: { lat: 1, lng: 2 }, distance_meters: 850, dishes: ["Masala Dosa", "Curd Rice"], price_from: 100 };
const lastRequest = () => vi.mocked(api).mock.lastCall![0];

beforeEach(() => {
  localStorage.clear();
  window.history.replaceState(null, "", "/restaurants");
});

it("lists restaurants with their distance and leads to the menu", async () => {
  localStorage.setItem("tomato.place", '{"lat":12.91234,"lng":77.61234}');
  fakeServer(api, { restaurants: { restaurants: [spice] } });
  show(<RestaurantList />);

  const link = await screen.findByRole("link", { name: /Spice Kitchen/ });
  expect(link).toHaveAttribute("href", `/restaurants/${ID}`);
  expect(link).toHaveTextContent("850 m");
  expect(link).toHaveTextContent("Masala Dosa, Curd Rice");
  expect(link).toHaveTextContent("From ₹100");
  expect(link.querySelector("img")!.getAttribute("src")).toMatch(/^\/food\/(masala-dosa|curd-rice)\.webp$/);
  // About a hundred metres are exact enough here, so small moves of the map do not ask the server again.
  expect(lastRequest()).toBe("restaurants?lat=12.912&lng=77.612");
});

it("searches restaurants and dishes after a short pause in typing", async () => {
  fakeServer(api, { restaurants: (path: string) => ({ restaurants: path.includes("q=") ? [] : [spice] }) });
  show(<RestaurantList />);
  await screen.findByText("Spice Kitchen");
  await userEvent.type(screen.getByRole("searchbox", { name: "Search for a restaurant or a dish" }), "dosa & co");

  expect(await screen.findByText("We found nothing for “dosa & co”. Try another dish or restaurant.")).toBeInTheDocument();
  expect(lastRequest()).toBe("restaurants?q=dosa+%26+co");
  expect(vi.mocked(api).mock.calls.length).toBeLessThan(5);
});

it("shows who serves a dish with one click, and everyone with a second", async () => {
  fakeServer(api, { restaurants: { restaurants: [spice] } });
  show(<RestaurantList />);
  await userEvent.click(screen.getByRole("button", { name: "Dosa" }));
  expect(await screen.findByRole("heading", { name: "Places for “Dosa”" })).toBeInTheDocument();
  expect(lastRequest()).toBe("restaurants?q=Dosa");
  expect(screen.getByRole("button", { name: "Dosa" })).toHaveAttribute("aria-pressed", "true");
  expect(screen.getByRole("searchbox")).toHaveValue("Dosa");
  // The address keeps the search, for going back from a menu and for sharing.
  expect(window.location.search).toBe("?q=Dosa");

  await userEvent.click(screen.getByRole("button", { name: "Dosa" }));
  expect(await screen.findByRole("heading", { name: "Restaurants" })).toBeInTheDocument();
  expect(window.location.search).toBe("");
});

it("starts with the search from the address", async () => {
  fakeServer(api, { restaurants: { restaurants: [spice] } });
  window.history.replaceState(null, "", "/restaurants?q=pizza");
  const write = vi.spyOn(window.history, "replaceState");
  show(<RestaurantList />);
  await screen.findByRole("heading", { name: "Places for “pizza”" });
  expect(vi.mocked(api).mock.calls.map(([path]) => path)).toEqual(["restaurants?q=pizza"]);
  // Next.js has not recorded the page yet at this moment. Writing now would break going back to it.
  expect(write).not.toHaveBeenCalled();
});

it("still works while an older server sends neither dishes nor prices", async () => {
  fakeServer(api, { restaurants: { restaurants: [{ ...spice, dishes: undefined, price_from: undefined }] } });
  show(<RestaurantList />);
  expect(await screen.findByRole("link", { name: /Spice Kitchen/ })).not.toHaveTextContent("From");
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
