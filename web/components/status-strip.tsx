import { type OrderStatus, STEPS } from "@/lib/types";

export const STATUS_NAMES: Record<OrderStatus, string> = {
  PLACED: "Placed",
  ACCEPTED: "Accepted",
  READY: "Ready",
  PICKED_UP: "On the way",
  DELIVERED: "Delivered",
  CANCELLED: "Cancelled",
};

const TONES: Record<OrderStatus, string> = {
  PLACED: "bg-amber-soft text-amber",
  ACCEPTED: "bg-amber-soft text-amber",
  READY: "bg-amber-soft text-amber",
  PICKED_UP: "bg-tomato-soft text-tomato-deep",
  DELIVERED: "bg-leaf-soft text-leaf",
  CANCELLED: "bg-canvas text-muted",
};

export function StatusBadge({ status }: { status: OrderStatus }) {
  return (
    <span className={`inline-flex rounded-control px-2 py-1 text-sm font-semibold whitespace-nowrap ${TONES[status]}`}>
      {STATUS_NAMES[status]}
    </span>
  );
}

/** The five steps of every order. Customers, kitchens, riders and admins all see this same strip. */
export function StatusStrip({ status }: { status: OrderStatus }) {
  if (status === "CANCELLED") return <StatusBadge status={status} />;
  const current = STEPS.indexOf(status);
  const finished = status === "DELIVERED";

  return (
    <ol aria-label="Order progress" className="isolate grid grid-cols-5">
      {STEPS.map((step, index) => {
        const done = index < current || finished;
        const colour = finished ? "bg-leaf" : index <= current ? "bg-tomato" : "bg-line";
        return (
          <li key={step} aria-current={index === current ? "step" : undefined} className="relative pt-6 text-center">
            {index > 0 && <span className={`absolute top-1.5 right-1/2 h-1 w-full transition-colors duration-500 ${colour}`} />}
            <span
              className={`absolute top-0 left-1/2 z-10 size-4 -translate-x-1/2 rounded-full ring-4 ring-surface transition-colors duration-500 ${colour} ${index === current && !finished ? "animate-beat" : ""}`}
            />
            <span className={`text-xs sm:text-sm ${index === current ? "font-bold" : done ? "" : "text-muted"}`}>
              {STATUS_NAMES[step]}
              {done && <span className="sr-only">, done</span>}
            </span>
          </li>
        );
      })}
    </ol>
  );
}
