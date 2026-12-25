import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { leaveTo } from "@/lib/leave";
import { SignUpForm } from "./sign-up-form";

vi.mock("@/lib/leave", () => ({ leaveTo: vi.fn() }));
vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));
// The real map needs a browser that draws. This one sets a place at a click.
vi.mock("./place-picker", () => ({
  PlacePicker: ({ onChange }: { onChange: (place: object) => void }) => (
    <button type="button" onClick={() => onChange({ lat: 12.9, lng: 77.6 })}>Pick a place</button>
  ),
}));

beforeEach(() => {
  vi.mocked(leaveTo).mockReset();
  vi.mocked(api).mockReset();
  vi.mocked(api).mockImplementation(async (_, options) => ({ id: "1", role: (options!.body as { role: string }).role }));
});

async function fill(name: string) {
  await userEvent.type(screen.getByLabelText(name), "Asha");
  await userEvent.type(screen.getByLabelText("Email"), "asha@example.com");
  await userEvent.type(screen.getByLabelText("Password"), "a-long-password");
}
const submit = () => userEvent.click(screen.getByRole("button", { name: "Create account" }));
const account = { name: "Asha", email: "asha@example.com", password: "a-long-password" };

it("creates a customer account", async () => {
  render(<SignUpForm />);
  expect(screen.getByRole("radio", { name: /Order food/ })).toBeChecked();
  await fill("Your name");
  await submit();
  expect(api).toHaveBeenCalledWith("account", { body: { ...account, role: "CUSTOMER" } });
  expect(leaveTo).toHaveBeenCalledWith("/restaurants");
});

it("asks a restaurant where it is", async () => {
  render(<SignUpForm />);
  await userEvent.click(screen.getByRole("radio", { name: /Run a restaurant/ }));
  await fill("Restaurant name");
  await submit();
  expect(await screen.findByRole("alert")).toHaveTextContent("Show on the map where the restaurant is");
  expect(api).not.toHaveBeenCalled();

  await userEvent.click(screen.getByRole("button", { name: "Pick a place" }));
  await submit();
  expect(api).toHaveBeenCalledWith("account", {
    body: { ...account, role: "RESTAURANT", location: { lat: 12.9, lng: 77.6 } },
  });
  expect(leaveTo).toHaveBeenCalledWith("/kitchen");
});

it("starts with the choice made on the first page", async () => {
  render(<SignUpForm role="RIDER" />);
  expect(screen.getByRole("radio", { name: /Deliver/ })).toBeChecked();
});
