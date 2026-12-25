import { readdirSync, readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import credits from "./photo-credits.json";
import { coverOf, CRAVINGS, PHOTOS, photoOf } from "./photos";

const photosAt = (folder: string) => readdirSync(folder).filter((file) => file.endsWith(".webp")).map((file) => file.replace(".webp", "")).sort();
const files = photosAt("public/food");

describe("the photo of a dish", () => {
  it.each([
    ["Masala Dosa", "masala-dosa"],
    ["CHICKEN DUM BIRYANI", "hyderabadi-biryani"],
    ["Vegetable Dum Biryani", "biryani"],
    ["Garlic Naan", "naan"],
    ["Ghee-roast dosa (large)", "masala-dosa"],
  ])("shows %s as %s", (dish, photo) => expect(photoOf(dish)).toBe(`/food/${photo}.webp`));

  it("follows the most exact words, so vegetarian dishes do not show meat", () => {
    expect(photoOf("Crispy Paneer Burger")).toBe("/food/veggie-burger.webp");
    expect(photoOf("Paneer Tikka Masala")).toBe("/food/kadai-paneer.webp");
    expect(photoOf("Paneer Tikka Pizza")).toBe("/food/pizza.webp");
    expect(photoOf("Chilli Paneer")).toBe("/food/chilli-paneer.webp");
  });

  it.each([
    ["Chicken Thukpa", "thukpa"],
    ["Tandoori Momos", "momo-food"],
    ["Mutton Seekh Kebab", "kebab"],
    ["Paneer Power Bowl", "buddha-bowl"],
    ["Brownie with Ice Cream", "chocolate-brownie"],
    ["Paneer Tikka", "paneer-tikka"],
    ["Chicken Curry", "chicken-karahi"],
  ])("goes by the kind of dish before its ingredients: %s", (dish, photo) => {
    expect(photoOf(dish)).toBe(`/food/${photo}.webp`);
  });

  it("matches whole words only, and shows nothing rather than something wrong", () => {
    expect(photoOf("Price of the day")).toBeNull();
    expect(photoOf("Chef's surprise")).toBeNull();
    expect(photoOf("")).toBeNull();
  });
});

describe("the cover of a restaurant", () => {
  const dishes = ["Chef's surprise", "Masala Dosa", "Rava Idli", "Curd Rice", "Filter Coffee"];

  it("is always the same for one restaurant, but differs between restaurants with similar menus", () => {
    const covers = Array.from({ length: 20 }, (_, n) => coverOf(`restaurant-${n}`, dishes));
    expect(coverOf("restaurant-3", dishes)).toBe(covers[3]);
    expect(new Set(covers).size).toBeGreaterThan(2);
    expect(covers).not.toContain(null);
  });

  it("shows the dish that was searched for", () => {
    for (let n = 0; n < 9; n++) expect(coverOf(`restaurant-${n}`, dishes, "dosa")).toBe("/food/masala-dosa.webp");
    expect(coverOf("x", dishes, "Hauz Khas")).toBe(coverOf("x", dishes));
  });

  it("is empty when no dish has a photo", () => expect(coverOf("x", ["Chef's surprise"])).toBeNull());
});

describe("the photos themselves", () => {
  it("all exist, and none is left over", () => {
    expect(Object.keys(PHOTOS).sort()).toEqual(files);
    for (const { photo } of CRAVINGS) expect(files).toContain(photo);
  });

  it("all name their author, licence and source, as the licences ask", () => {
    expect(credits.map(({ photo }) => photo).sort()).toEqual(files);
    for (const credit of credits) {
      expect(credit.author, credit.photo).not.toBe("");
      expect(credit.title + credit.author, credit.photo).not.toMatch(/&#?\w+;|<\w/);
      expect(credit.license, credit.photo).toMatch(/^(CC0|CC BY(-SA)? \d|Public domain)/);
      expect(credit.source, credit.photo).toMatch(/^https:\/\/commons\.wikimedia\.org\//);
      expect(credit.license_url, credit.photo).toMatch(/^(https?:\/\/|$)/);
    }
  });

  it("are small enough for phones", () => {
    for (const file of files) expect(readFileSync(`public/food/${file}.webp`).length, file).toBeLessThan(110_000);
    expect(photosAt("public/food/small")).toEqual(files);
    for (const file of files) expect(readFileSync(`public/food/small/${file}.webp`).length, file).toBeLessThan(25_000);
  });
});
