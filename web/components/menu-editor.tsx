"use client";

import { type FormEvent, useRef } from "react";
import useSWR from "swr";
import { api, useAction } from "@/lib/api";
import { money } from "@/lib/format";
import { photoOf } from "@/lib/photos";
import type { Dish } from "@/lib/types";
import { ConfirmButton } from "./confirm-button";
import { Field } from "./field";
import { FoodPhoto } from "./food-photo";
import { ErrorNotice } from "./notice";
import { useSession } from "./session";
import { Empty, LoadError, Loading } from "./states";

export function MenuEditor() {
  const { id } = useSession();
  const path = `restaurants/${id}/menu`;
  const { data, error, mutate } = useSWR<{ items: Dish[] }>(path);
  const form = useRef<HTMLFormElement>(null);
  const adding = useAction(async (values: FormData) => {
    await api(path, { body: { name: values.get("name"), price: Number(values.get("price")) } });
    await mutate();
    form.current?.reset();
    form.current?.querySelector("input")?.focus();
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void adding.run(new FormData(event.currentTarget));
  }

  return (
    <div className="grid grid-cols-1 gap-5">
      <h1>Menu</h1>
      <form ref={form} onSubmit={submit} className="card grid items-end gap-4 sm:grid-cols-[1fr_10rem_auto]">
        <Field label="Dish" name="name" required maxLength={100} autoComplete="off" />
        <Field label="Price in ₹" name="price" type="number" inputMode="decimal" min="0.01" max="999999.99" step="0.01" required />
        <button className="button" disabled={adding.pending}>{adding.pending ? "Adding…" : "Add dish"}</button>
        {adding.error && <div className="sm:col-span-3"><ErrorNotice>{adding.error}</ErrorNotice></div>}
      </form>
      {!data ? (
        error ? <LoadError error={error} retry={mutate} /> : <Loading />
      ) : data.items.length === 0 ? (
        <Empty>Your menu is empty. Add your first dish above.</Empty>
      ) : (
        <ul className="card divide-y divide-line py-0 sm:py-0">
          {data.items.map((dish) => (
            <li key={dish.id} className="flex items-center gap-4 py-3">
              <FoodPhoto small src={photoOf(dish.name)} className="h-12 w-16 shrink-0 rounded-control" />
              <div className="min-w-0 flex-1 items-center justify-between gap-4 sm:flex">
                <p className="min-w-0 font-semibold break-words">{dish.name}</p>
                <p className="number">{money(dish.price)}</p>
              </div>
              <ConfirmButton
                label="Remove"
                about={dish.name}
                question={`Take ${dish.name} off the menu?`}
                yes="Yes, remove it"
                no="Keep it"
                onConfirm={async () => {
                  await api(`${path}/${dish.id}`, { method: "DELETE" });
                  await mutate();
                }}
              />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
