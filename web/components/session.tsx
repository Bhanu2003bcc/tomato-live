"use client";

import { createContext, useContext } from "react";
import { SWRConfig } from "swr";
import { api, ApiError } from "@/lib/api";
import type { Role } from "@/lib/pages";

type Person = { id: string; role: Role };
const SessionContext = createContext<Person | null>(null);

export function useSession(): Person {
  const person = useContext(SessionContext);
  if (!person) throw new Error("This page needs a signed-in person");
  return person;
}

/** Who is signed in, and how the pages below load their data. */
export function Session({ person, children }: { person: Person; children: React.ReactNode }) {
  return (
    <SessionContext value={person}>
      <SWRConfig
        value={{
          fetcher: (path: string) => api(path),
          keepPreviousData: true,
          // A refusal stays a refusal. Only failures of the server or the connection are worth another try.
          shouldRetryOnError: (error) => !(error instanceof ApiError) || error.status === 0 || error.status >= 500,
        }}
      >
        {children}
      </SWRConfig>
    </SessionContext>
  );
}
