import { describe, expect, it } from "vitest";
import { tokenFor } from "@/test/tokens";
import { homeFor, roleForPage } from "./pages";
import { readSession } from "./session";

describe("readSession", () => {
  it("reads who is signed in from the token", () => {
    expect(readSession(tokenFor("RIDER", { id: "abc" }))).toMatchObject({ id: "abc", role: "RIDER" });
  });

  it.each([
    ["nothing", undefined],
    ["an empty value", ""],
    ["text that is not a token", "hello"],
    ["broken JSON", `a.${Buffer.from("{").toString("base64url")}.c`],
    ["JSON that is not an object", `a.${Buffer.from("null").toString("base64url")}.c`],
    ["an unknown role", tokenFor("OWNER")],
    ["a role that only looks known", tokenFor("toString")],
    ["an expired token", tokenFor("RIDER", { expiresIn: -1 })],
  ])("treats %s as signed out", (_, token) => {
    expect(readSession(token)).toBeNull();
  });
});

describe("pages by role", () => {
  it.each([
    ["CUSTOMER", "/restaurants"],
    ["RESTAURANT", "/kitchen"],
    ["RIDER", "/deliveries"],
    ["ADMIN", "/admin"],
  ] as const)("%s starts at %s, a page of that role", (role, home) => {
    expect(homeFor(role)).toBe(home);
    expect(roleForPage(home)).toBe(role);
    expect(roleForPage(`${home}/some/page`)).toBe(role);
  });

  it("knows the customer's order pages", () => {
    expect(roleForPage("/orders/123")).toBe("CUSTOMER");
  });

  it("does not guard public pages or names that only start the same", () => {
    expect(roleForPage("/sign-in")).toBeNull();
    expect(roleForPage("/administration")).toBeNull();
  });
});
