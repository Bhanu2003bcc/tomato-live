const rupees = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" });
const shortRupees = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", trailingZeroDisplay: "stripIfInteger" });
const clock = new Intl.DateTimeFormat("en-IN", { hour: "numeric", minute: "2-digit" });
const day = new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit" });

export const money = (amount: number) => rupees.format(amount);

/** For menus: without paise when there are none. Sums keep them, so that columns line up. */
export const price = (amount: number) => shortRupees.format(amount);

export const time = (iso: string) => clock.format(new Date(iso));

export const dayAndTime = (iso: string) => day.format(new Date(iso));

export function distance(meters: number) {
  const rounded = Math.round(meters / 10) * 10;
  return rounded < 1000 ? `${rounded} m` : `${(meters / 1000).toFixed(meters < 10_000 ? 1 : 0)} km`;
}

export function duration(seconds: number) {
  if (seconds < 60) return "less than a minute";
  const minutes = Math.ceil(seconds / 60);
  const [hours, rest] = [Math.floor(minutes / 60), minutes % 60];
  return hours === 0 ? `${rest} min` : rest === 0 ? `${hours} h` : `${hours} h ${rest} min`;
}
