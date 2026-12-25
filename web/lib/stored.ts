import { useMemo, useSyncExternalStore } from "react";

const listeners = new Set<() => void>();

function subscribe(listener: () => void) {
  listeners.add(listener);
  window.addEventListener("storage", listener);
  return () => {
    listeners.delete(listener);
    window.removeEventListener("storage", listener);
  };
}

/** A value this device remembers. Signing out forgets all of them. */
export function useStored<T>(key: string, fallback: T): [T, (value: T) => void] {
  const text = useSyncExternalStore(subscribe, () => localStorage.getItem(key), () => null);
  const stored = useMemo(() => {
    try {
      return text === null ? undefined : (JSON.parse(text) as T);
    } catch {
      return undefined;
    }
  }, [text]);

  function store(value: T) {
    localStorage.setItem(key, JSON.stringify(value));
    listeners.forEach((listener) => listener());
  }
  return [stored ?? fallback, store];
}
