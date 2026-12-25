"use client";

import { type FormEvent, useState } from "react";
import { api, useAction } from "@/lib/api";
import { ErrorNotice } from "./notice";

type Answer = { question: string; answer: string; answered_by: "AI" | "TEMPLATE" };
const SUGGESTIONS = ["Where is my order?", "Why is it taking so long?"];

export function SupportChat({ orderId }: { orderId: string }) {
  const [text, setText] = useState("");
  const [answers, setAnswers] = useState<Answer[]>([]);
  const { run, pending, error } = useAction(async (question: string) => {
    const answer = await api<Omit<Answer, "question">>("support/ask", { body: { order_id: orderId, question } });
    setAnswers((before) => [...before, { ...answer, question }]);
    setText("");
  });

  function submit(event: FormEvent) {
    event.preventDefault();
    if (text.trim()) void run(text.trim());
  }

  return (
    <section aria-labelledby="help" className="card grid gap-3">
      <h2 id="help">Questions about this order</h2>
      <div className="flex flex-wrap gap-2">
        {SUGGESTIONS.map((question) => (
          <button key={question} type="button" className="button button-quiet text-sm" onClick={() => run(question)} disabled={pending}>{question}</button>
        ))}
      </div>
      <div aria-live="polite" className="grid gap-4">
        {answers.map(({ question, answer, answered_by }, index) => (
          <div key={index} className="grid gap-2">
            <p className="max-w-[85%] justify-self-end rounded-card bg-tomato-soft px-3 py-2 break-words">{question}</p>
            <div className="max-w-[85%] rounded-card bg-canvas px-3 py-2">
              <p className="break-words whitespace-pre-line">{answer}</p>
              <p className="mt-1 text-sm text-muted">
                {answered_by === "AI" ? "Written by AI from your order's data" : "Automatic answer from your order's data"}
              </p>
            </div>
          </div>
        ))}
        {pending && <p className="text-muted">Looking at your order…</p>}
      </div>
      <ErrorNotice>{error}</ErrorNotice>
      <form onSubmit={submit} className="flex gap-2">
        <input aria-label="Your question" value={text} onChange={(event) => setText(event.target.value)} maxLength={500} placeholder="Ask something else" className="input" />
        <button className="button button-quiet" disabled={pending || !text.trim()}>Ask</button>
      </form>
    </section>
  );
}
