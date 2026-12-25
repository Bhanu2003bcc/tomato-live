"use client";

import type { FormEvent } from "react";
import { api, useAction } from "@/lib/api";
import { leaveTo } from "@/lib/leave";
import { homeFor, type Role, roleForPage } from "@/lib/pages";
import { keepOnlyFor } from "@/lib/stored";
import { Field, PasswordField } from "./field";
import { ErrorNotice } from "./notice";

/** Follows `next` only to a page of the person's own role, so a crafted link cannot lead to another website. */
function destination(role: Role, next: string | undefined) {
  return next && roleForPage(next.split("?")[0]!) === role ? next : homeFor(role);
}

export function SignInForm({ next }: { next?: string }) {
  const { run, pending, error } = useAction(async (form: FormData) => {
    const body = { email: form.get("email"), password: form.get("password") };
    const { id, role } = await api<{ id: string; role: Role }>("session", { body });
    keepOnlyFor(id);
    leaveTo(destination(role, next));
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void run(new FormData(event.currentTarget));
  }

  return (
    <form method="post" onSubmit={submit} className="grid gap-4">
      <Field label="Email" name="email" type="email" autoComplete="email" required maxLength={254} />
      <PasswordField autoComplete="current-password" />
      <ErrorNotice>{error}</ErrorNotice>
      <button className="button" disabled={pending}>{pending ? "Signing in…" : "Sign in"}</button>
    </form>
  );
}
