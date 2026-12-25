import { expect, test } from "@playwright/test";

const password = "a-long-password";

test("a new customer signs up, out and in again, and scripts never see the token", async ({ page, context }) => {
  const email = `asha-${crypto.randomUUID()}@example.com`;
  await page.goto("/sign-up");
  await page.getByLabel("Your name").fill("Asha");
  await page.getByLabel("Email").fill(email);
  await page.getByLabel("Password", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Create account" }).click();
  await expect(page).toHaveURL("/restaurants");

  const session = (await context.cookies()).find((cookie) => cookie.name === "__Host-session");
  expect(session).toMatchObject({ httpOnly: true, secure: true, sameSite: "Lax", path: "/" });
  expect(await page.evaluate(() => document.cookie + JSON.stringify({ ...localStorage, ...sessionStorage }))).not.toContain("ey");

  await page.goto("/admin");
  await expect(page).toHaveURL("/restaurants");
  await page.getByRole("button", { name: "Sign out" }).click();
  await expect(page).toHaveURL("/");
  await page.goto("/orders");
  await expect(page).toHaveURL("/sign-in?next=%2Forders");

  await page.getByLabel("Email").fill(email);
  await page.getByLabel("Password", { exact: true }).fill("a-wrong-password");
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.getByRole("alert").filter({ hasText: "Invalid email or password" })).toBeVisible();
  await page.getByLabel("Password", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page).toHaveURL("/orders");
});

test("an email can be used only once", async ({ page }) => {
  const email = `ravi-${crypto.randomUUID()}@example.com`;
  const body = { email, password, name: "Ravi", role: "RIDER" };
  const headers = { origin: "http://localhost:3000" };
  expect((await page.request.post("/api/account", { data: body, headers })).status()).toBe(201);
  await page.context().clearCookies();

  await page.goto("/sign-up?role=RIDER");
  await page.getByLabel("Your name").fill("Ravi");
  await page.getByLabel("Email").fill(email);
  await page.getByLabel("Password", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Create account" }).click();
  await expect(page.getByRole("alert").filter({ hasText: "Email is already registered" })).toBeVisible();
});
