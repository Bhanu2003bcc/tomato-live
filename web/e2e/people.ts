import { type APIRequestContext, type Browser, expect, type Page } from "@playwright/test";

export const PASSWORD = "a-long-password";
const headers = { origin: "http://localhost:3000" };

export type Spot = { lat: number; lng: number };

/** Every test plays somewhere else, so its orders only reach its own riders. */
export const somewhere = (): Spot => ({ lat: round(Math.random() * 100 - 50), lng: round(Math.random() * 300 - 150) });
const round = (value: number) => Number(value.toFixed(5));
export const near = ({ lat, lng }: Spot, by = 0.004): Spot => ({ lat: round(lat + by), lng: round(lng + by) });

export type Person = { id: string; name: string; page: Page; request: APIRequestContext };

/** Someone with an own browser, already signed in, standing at the given place. */
export async function join(browser: Browser, role: "CUSTOMER" | "RESTAURANT" | "RIDER", name: string, spot: Spot): Promise<Person> {
  const context = await browser.newContext({
    geolocation: { latitude: spot.lat, longitude: spot.lng },
    permissions: ["geolocation"],
  });
  const data = { email: `${crypto.randomUUID()}@example.com`, password: PASSWORD, name, role, location: spot };
  const answer = await context.request.post("/api/account", { data, headers });
  expect(answer.status()).toBe(201);
  const person = { id: (await answer.json()).id, name, page: await context.newPage(), request: context.request };
  if (role === "RESTAURANT") await act(person, `restaurants/${person.id}/menu`, { name: "Paneer Wrap", price: 150 });
  return person;
}

/** An order for the first dish on the menu, already paid unless asked otherwise. */
export async function order(customer: Person, kitchen: Person, to: Spot, { paid = true } = {}): Promise<string> {
  const menu = await (await customer.request.get(`/api/restaurants/${kitchen.id}/menu`)).json();
  const answer = await customer.request.post("/api/orders", {
    data: { restaurant_id: kitchen.id, items: [{ menu_item_id: menu.items[0].id, quantity: 2 }], delivery_location: to },
    headers: { ...headers, "idempotency-key": crypto.randomUUID() },
  });
  expect(answer.status()).toBe(201);
  const { id } = await answer.json();
  if (paid) {
    await act(customer, `payments/mock/${id}`, { succeed: true });
    const status = async () => (await (await customer.request.get(`/api/orders/${id}/details`)).json()).payment_status;
    await expect.poll(status).toBe("SUCCEEDED");
  }
  return id;
}

/** Does something without the screens, for people who are not the subject of a test. */
export async function act(person: Person, path: string, data: object = {}) {
  const answer = await person.request.post(`/api/${path}`, { data, headers });
  expect(answer.ok(), `${path}: ${answer.status()} ${await answer.text()}`).toBe(true);
}

/** The admin account comes from the backend's settings ADMIN_EMAIL and ADMIN_PASSWORD. */
export async function signInAsAdmin(page: Page) {
  await page.goto("/sign-in");
  await page.getByLabel("Email").fill(process.env.ADMIN_EMAIL ?? "admin@example.com");
  await page.getByLabel("Password", { exact: true }).fill(process.env.ADMIN_PASSWORD ?? "admin-password");
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page).toHaveURL("/admin");
}
