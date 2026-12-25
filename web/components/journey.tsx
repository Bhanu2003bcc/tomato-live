"use client";

import { type KeyboardEvent, useRef, useState } from "react";
import { STEPS } from "@/lib/types";
import { STATUS_NAMES } from "./status-strip";

const STORY = [
  ["Customer", "Chooses dishes, sets the place on the map and pays."],
  ["Restaurant", "Accepts the order as soon as it is paid and starts cooking."],
  ["Restaurant", "Marks the food as ready. The nearest free rider gets the offer and has 30 seconds to answer."],
  ["Rider", "Picks up the food. The customer sees the rider move on the map, with an estimated arrival time."],
  ["Rider", "Hands over the food and marks the order as delivered."],
] as const;

export function Journey() {
  const [open, setOpen] = useState(0);
  const tabs = useRef<(HTMLButtonElement | null)[]>([]);
  const [who, what] = STORY[open]!;

  function move(event: KeyboardEvent) {
    const last = STEPS.length - 1;
    const next = {
      ArrowRight: open === last ? 0 : open + 1,
      ArrowLeft: open === 0 ? last : open - 1,
      Home: 0,
      End: last,
    }[event.key];
    if (next === undefined) return;
    event.preventDefault();
    setOpen(next);
    tabs.current[next]?.focus();
  }

  return (
    <div className="card">
      <div role="tablist" aria-label="Steps of an order" className="isolate grid grid-cols-5" onKeyDown={move}>
        {STEPS.map((step, index) => {
          const colour = index <= open ? "bg-tomato" : "bg-line";
          return (
            <button
              key={step}
              ref={(tab) => void (tabs.current[index] = tab)}
              type="button"
              role="tab"
              id={`step-${index}`}
              aria-selected={index === open}
              aria-controls="step-story"
              tabIndex={index === open ? 0 : -1}
              onClick={() => setOpen(index)}
              className={`group relative min-h-14 pt-7 pb-2 text-xs sm:text-sm ${index === open ? "font-bold" : "text-muted hover:text-ink"}`}
            >
              {index > 0 && <span className={`absolute top-2.5 right-1/2 h-1 w-full transition-colors duration-300 ${colour}`} />}
              <span className={`absolute top-1 left-1/2 z-10 size-4 -translate-x-1/2 rounded-full ring-4 ring-surface transition duration-300 group-hover:scale-125 ${colour}`} />
              {STATUS_NAMES[step]}
            </button>
          );
        })}
      </div>
      <div role="tabpanel" id="step-story" aria-labelledby={`step-${open}`} className="mt-4 min-h-28 border-t border-line pt-4 sm:min-h-24">
        <p className="font-semibold">{who}</p>
        <p className="mt-1 text-muted">{what}</p>
      </div>
    </div>
  );
}
