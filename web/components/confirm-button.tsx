"use client";

import { useRef } from "react";
import { useAction } from "@/lib/api";
import { ErrorNotice } from "./notice";

type Props = {
  label: string;
  /** Completes the label for screen readers when several of these buttons look the same. */
  about?: string;
  question: string;
  yes: string;
  no: string;
  onConfirm: () => Promise<unknown>;
};

/** Asks before doing something that cannot be undone. */
export function ConfirmButton({ label, about, question, yes, no, onConfirm }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const { run, pending, error } = useAction(async () => {
    await onConfirm();
    dialog.current?.close();
  });

  return (
    <>
      <button type="button" className="button button-quiet" aria-label={about && `${label} ${about}`} onClick={() => dialog.current?.showModal()}>
        {label}
      </button>
      <dialog ref={dialog} aria-label={question} className="card m-auto w-[min(24rem,calc(100vw-2rem))] text-ink backdrop:bg-ink/50">
        <div className="grid gap-4">
          <p className="text-lg font-semibold">{question}</p>
          <ErrorNotice>{error}</ErrorNotice>
          <div className="flex flex-wrap justify-end gap-3">
            <button type="button" className="button button-quiet" onClick={() => dialog.current?.close()}>{no}</button>
            <button type="button" className="button" onClick={() => run()} disabled={pending}>{yes}</button>
          </div>
        </div>
      </dialog>
    </>
  );
}
