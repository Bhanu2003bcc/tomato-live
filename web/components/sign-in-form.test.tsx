import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { leaveTo } from "@/lib/leave";
import { SignInForm } from "./sign-in-form";

vi.mock("@/lib/leave", () => ({ leaveTo: vi.fn() }));
vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));

beforeEach(() => {
  vi.mocked(leaveTo).mockReset();
  vi.mocked(api).mockReset();
  vi.mocked(api).mockResolvedValue({ id: "1", role: "CUSTOMER" });
});

async function signIn(next?: string) {
  render(<SignInForm next={next} />);
  await userEvent.type(screen.getByLabelText("Email"), "asha@example.com");
  await userEvent.type(screen.getByLabelText("Password"), "a-long-password");
  await userEvent.click(screen.getByRole("button", { name: "Sign in" }));
}

it("signs in and opens the first page of that role", async () => {
  await signIn();
  expect(api).toHaveBeenCalledWith("session", { body: { email: "asha@example.com", password: "a-long-password" } });
  expect(leaveTo).toHaveBeenCalledWith("/restaurants");
});

it("forgets what somebody else left on this device", async () => {
  localStorage.setItem("tomato.person", "2");
  localStorage.setItem("tomato.place", "{}");
  await signIn();
  expect(localStorage.getItem("tomato.place")).toBeNull();
});

it("continues where the person wanted to go", async () => {
  await signIn("/orders/123?a=b");
  expect(leaveTo).toHaveBeenCalledWith("/orders/123?a=b");
});

it.each(["https://evil.example/orders", "//evil.example/orders", "/\\evil.example", "/admin", "javascript:alert(1)"])(
  "never follows a link to %s",
  async (next) => {
    await signIn(next);
    expect(leaveTo).toHaveBeenCalledWith("/restaurants");
  },
);

it("says what went wrong and lets the person try again", async () => {
  vi.mocked(api).mockRejectedValue(new Error("Invalid email or password"));
  await signIn();
  expect(await screen.findByRole("alert")).toHaveTextContent("Invalid email or password");
  expect(screen.getByRole("button", { name: "Sign in" })).toBeEnabled();
  expect(leaveTo).not.toHaveBeenCalled();
});

it("can show the password", async () => {
  render(<SignInForm />);
  await userEvent.click(screen.getByRole("button", { name: "Show password" }));
  expect(screen.getByLabelText("Password")).toHaveAttribute("type", "text");
});
