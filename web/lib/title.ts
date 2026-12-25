import { useEffect } from "react";

/** Shows in the browser tab how much waits for an answer, for people who have another tab open. */
export function useWaitingCount(count: number, page: string) {
  useEffect(() => {
    document.title = `${count > 0 ? `(${count}) ` : ""}${page} · Tomato Live`;
  }, [count, page]);
}
