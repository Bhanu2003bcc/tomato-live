import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { expect, it } from "vitest";
import { Journey } from "./journey";

it("explains each step of an order when it is chosen", async () => {
  render(<Journey />);
  const panel = screen.getByRole("tabpanel");
  expect(screen.getByRole("tab", { name: "Placed" })).toHaveAttribute("aria-selected", "true");
  expect(panel).toHaveTextContent("Customer");

  await userEvent.click(screen.getByRole("tab", { name: "On the way" }));
  expect(screen.getByRole("tab", { name: "On the way" })).toHaveAttribute("aria-selected", "true");
  expect(panel).toHaveTextContent("Rider");
});

it("works with the arrow keys", async () => {
  render(<Journey />);
  await userEvent.tab();
  await userEvent.keyboard("{ArrowRight}{ArrowRight}");
  expect(screen.getByRole("tab", { name: "Ready" })).toHaveFocus();
  expect(screen.getByRole("tab", { name: "Ready" })).toHaveAttribute("aria-selected", "true");
  await userEvent.keyboard("{Home}{ArrowLeft}");
  expect(screen.getByRole("tab", { name: "Delivered" })).toHaveFocus();
});
