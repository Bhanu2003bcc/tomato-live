import { act, renderHook } from "@testing-library/react";
import { beforeEach, expect, it } from "vitest";
import { keepOnlyFor, useStored } from "./stored";

beforeEach(() => localStorage.clear());

it("remembers a value and shares it between components", () => {
  const first = renderHook(() => useStored("tomato.test", 0));
  const second = renderHook(() => useStored("tomato.test", 0));
  expect(first.result.current[0]).toBe(0);

  act(() => first.result.current[1](5));
  expect(second.result.current[0]).toBe(5);
  expect(localStorage.getItem("tomato.test")).toBe("5");
});

it("starts again when the stored text is broken", () => {
  localStorage.setItem("tomato.test", "{oops");
  expect(renderHook(() => useStored("tomato.test", 7)).result.current[0]).toBe(7);
});

it("keeps what a person stored when they come back, but not for the next person", () => {
  keepOnlyFor("asha");
  localStorage.setItem("tomato.place", "1");
  keepOnlyFor("asha");
  expect(localStorage.getItem("tomato.place")).toBe("1");
  keepOnlyFor("ravi");
  expect(localStorage.getItem("tomato.place")).toBeNull();
});
