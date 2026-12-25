import { render, screen, within } from "@testing-library/react";
import { expect, it } from "vitest";
import { StatusStrip } from "./status-strip";

const steps = () => within(screen.getByRole("list", { name: "Order progress" })).getAllByRole("listitem");

it("shows the five steps and marks the current one", () => {
  render(<StatusStrip status="READY" />);

  expect(steps().map((step) => step.textContent)).toEqual(["Placed, done", "Accepted, done", "Ready", "On the way", "Delivered"]);
  expect(steps()[2]).toHaveAttribute("aria-current", "step");
  expect(steps().filter((step) => step.hasAttribute("aria-current"))).toHaveLength(1);
});

it("marks everything as done at the end", () => {
  render(<StatusStrip status="DELIVERED" />);
  expect(steps()[4]).toHaveTextContent("Delivered, done");
});

it("says plainly that an order was cancelled", () => {
  render(<StatusStrip status="CANCELLED" />);
  expect(screen.getByText("Cancelled")).toBeInTheDocument();
  expect(screen.queryByRole("list")).toBeNull();
});
