"use client";

import { type FormEvent, useState } from "react";
import { api, useAction } from "@/lib/api";
import { leaveTo } from "@/lib/leave";
import { homeFor, type Role } from "@/lib/pages";
import { keepOnlyFor } from "@/lib/stored";
import type { Place } from "@/lib/types";
import { Field, PasswordField } from "./field";
import { ErrorNotice } from "./notice";
import { PlacePicker } from "./place-picker";

const CHOICES = [
  { role: "CUSTOMER", name: "Order food", about: "Choose a restaurant and follow your order live" },
  { role: "RESTAURANT", name: "Run a restaurant", about: "Take orders and keep your menu" },
  { role: "RIDER", name: "Deliver", about: "Get offers near you and bring the food" },
] as const;

export type NewRole = (typeof CHOICES)[number]["role"];

export function SignUpForm({ role: chosen = "CUSTOMER" }: { role?: NewRole }) {
  const [role, setRole] = useState<NewRole>(chosen);
  const [location, setLocation] = useState<Place | null>(null);
  const { run, pending, error } = useAction(async (form: FormData) => {
    const restaurant = role === "RESTAURANT";
    if (restaurant && !location) throw new Error("Show on the map where the restaurant is");
    const body = { name: form.get("name"), email: form.get("email"), password: form.get("password"), role };
    const account = await api<{ id: string; role: Role }>("account", { body: restaurant ? { ...body, location } : body });
    keepOnlyFor(account.id);
    leaveTo(homeFor(account.role));
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void run(new FormData(event.currentTarget));
  }

  return (
    <form method="post" onSubmit={submit} className="grid gap-4">
      <fieldset>
        <legend className="mb-1.5 font-medium">What would you like to do?</legend>
        <div className="grid gap-2">
          {CHOICES.map((choice) => (
            <label key={choice.role} className="flex items-start gap-3 rounded-control border border-line p-3 transition-colors hover:border-edge has-checked:border-tomato has-checked:bg-tomato-soft">
              <input type="radio" name="role" checked={role === choice.role} onChange={() => setRole(choice.role)} className="mt-1 size-4 accent-tomato" />
              <span>
                <span className="block font-semibold">{choice.name}</span>
                <span className="block text-sm text-muted">{choice.about}</span>
              </span>
            </label>
          ))}
        </div>
      </fieldset>
      <Field label={role === "RESTAURANT" ? "Restaurant name" : "Your name"} name="name" autoComplete={role === "RESTAURANT" ? "organization" : "name"} required maxLength={100} />
      {role === "RESTAURANT" && (
        <PlacePicker value={location} onChange={setLocation} hint="Move the map until the pin is on your restaurant." />
      )}
      <Field label="Email" name="email" type="email" autoComplete="email" required maxLength={254} />
      <PasswordField autoComplete="new-password" minLength={8} hint="At least 8 characters" />
      <ErrorNotice>{error}</ErrorNotice>
      <button className="button" disabled={pending}>{pending ? "Creating your account…" : "Create account"}</button>
    </form>
  );
}
