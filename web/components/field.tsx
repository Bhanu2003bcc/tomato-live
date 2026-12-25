"use client";

import { type ComponentProps, useId, useState } from "react";

type Props = ComponentProps<"input"> & { label: string; hint?: string };

export function Field({ label, hint, ...input }: Props) {
  const id = useId();
  return (
    <div className="grid gap-1.5">
      <label htmlFor={id} className="font-medium">{label}</label>
      <input id={id} aria-describedby={hint ? `${id}-hint` : undefined} className="input" {...input} />
      {hint && <p id={`${id}-hint`} className="text-sm text-muted">{hint}</p>}
    </div>
  );
}

export function PasswordField(input: Omit<Props, "label" | "type">) {
  const [visible, setVisible] = useState(false);
  return (
    <div className="relative">
      <Field label="Password" name="password" type={visible ? "text" : "password"} required maxLength={72} {...input} />
      <button
        type="button"
        aria-label={visible ? "Hide password" : "Show password"}
        onClick={() => setVisible(!visible)}
        className="absolute -top-2.5 right-0 min-h-11 px-1 text-sm font-semibold text-muted hover:text-ink"
      >
        {visible ? "Hide" : "Show"}
      </button>
    </div>
  );
}
