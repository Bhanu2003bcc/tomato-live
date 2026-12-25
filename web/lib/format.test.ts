import { describe, expect, it } from "vitest";
import { distance, duration, money, price } from "./format";

describe("format", () => {
  it("leaves out needless paise on menus", () => {
    expect(price(1300)).toBe("₹1,300");
    expect(price(80.5)).toBe("₹80.50");
  });

  it("writes money with two decimals and Indian grouping", () => {
    expect(money(300)).toBe("₹300.00");
    expect(money(123456.5)).toBe("₹1,23,456.50");
  });

  it("writes short distances in metres and long ones in kilometres", () => {
    expect(distance(83)).toBe("80 m");
    expect(distance(994)).toBe("990 m");
    expect(distance(996)).toBe("1.0 km");
    expect(distance(2340)).toBe("2.3 km");
    expect(distance(12_840)).toBe("13 km");
  });

  it("rounds waiting times up, so nobody is promised too much", () => {
    expect(duration(0)).toBe("less than a minute");
    expect(duration(59)).toBe("less than a minute");
    expect(duration(60)).toBe("1 min");
    expect(duration(61)).toBe("2 min");
    expect(duration(3600)).toBe("1 h");
    expect(duration(5000)).toBe("1 h 24 min");
  });
});
