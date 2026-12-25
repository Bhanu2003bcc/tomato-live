import { expect, test } from "@playwright/test";
import { join, near, order, somewhere } from "./people";

test("a restaurant keeps its menu, and cooks an order that a rider then delivers", async ({ browser }) => {
  const spot = somewhere();
  const kitchen = await join(browser, "RESTAURANT", "Spice Kitchen", spot);
  const rider = await join(browser, "RIDER", "Ravi", near(spot));
  const customer = await join(browser, "CUSTOMER", "Asha", near(spot, 0.01));

  await kitchen.page.goto("/kitchen/menu");
  await kitchen.page.getByLabel("Dish").fill("Masala Dosa");
  await kitchen.page.getByLabel("Price in ₹").fill("120.50");
  await kitchen.page.getByRole("button", { name: "Add dish" }).click();
  await expect(kitchen.page.getByText("₹120.50")).toBeVisible();
  await kitchen.page.getByRole("button", { name: "Remove Paneer Wrap" }).click();
  await kitchen.page.getByRole("button", { name: "Yes, remove it" }).click();
  await expect(kitchen.page.getByText("Paneer Wrap", { exact: true })).toBeHidden();

  await rider.page.goto("/deliveries");
  await rider.page.getByRole("switch", { name: "Take deliveries" }).click();
  await expect(rider.page.getByText(/^New offers appear here/)).toBeVisible();

  await kitchen.page.getByRole("link", { name: "Kitchen", exact: true }).click();
  await order(customer, kitchen, near(spot, 0.01));
  await kitchen.page.getByRole("button", { name: "Accept order of Asha" }).click();
  await kitchen.page.getByRole("button", { name: "Food is ready for Asha" }).click();
  await expect(kitchen.page.getByRole("region", { name: "Ready for pickup" })).toContainText("Asha");

  await expect(rider.page.getByRole("timer")).toBeVisible();
  await rider.page.getByRole("button", { name: "Accept" }).click();
  await expect(rider.page.getByRole("heading", { name: "Pick up at Spice Kitchen" })).toBeVisible();
  await expect(kitchen.page.getByText("Ravi will pick this up")).toBeVisible();
  await rider.page.getByRole("button", { name: "I have the food" }).click();
  await expect(rider.page.getByRole("heading", { name: "Bring it to Asha" })).toBeVisible();
  await rider.page.getByRole("button", { name: "Delivered" }).click();
  await expect(rider.page.getByText("Nothing to deliver right now.")).toBeVisible();

  await rider.page.getByRole("link", { name: "Past deliveries" }).click();
  await expect(rider.page.getByRole("listitem").filter({ hasText: "Spice Kitchen" })).toContainText("Delivered");
  await kitchen.page.getByRole("link", { name: "Past orders" }).click();
  await expect(kitchen.page.getByRole("listitem").filter({ hasText: "2 × Masala Dosa" })).toContainText("₹241.00");
});

test("an offer the rider declines goes away", async ({ browser }) => {
  const spot = somewhere();
  const kitchen = await join(browser, "RESTAURANT", "Kitchen", spot);
  const rider = await join(browser, "RIDER", "Ravi", spot);
  const customer = await join(browser, "CUSTOMER", "Asha", spot);
  await rider.page.goto("/deliveries");
  await rider.page.getByRole("switch").click();

  await order(customer, kitchen, spot);
  await kitchen.page.goto("/kitchen");
  await kitchen.page.getByRole("button", { name: "Accept order of Asha" }).click();
  await kitchen.page.getByRole("button", { name: "Food is ready for Asha" }).click();
  await rider.page.getByRole("button", { name: "Decline" }).click();
  await expect(rider.page.getByRole("button", { name: "Decline" })).toBeHidden();
  await expect(kitchen.page.getByText("Looking for a rider")).toBeVisible();
});
