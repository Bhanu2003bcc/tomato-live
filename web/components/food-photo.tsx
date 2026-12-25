/** A decorative photo: the text beside it always says what it shows. Without a photo it is a quiet empty plate. */
export function FoodPhoto({ src, className = "", first = false, small = false, ...sizes }: {
  src: string | null;
  className?: string;
  /** For the photo people see first. The others load when they come near. */
  first?: boolean;
  /** For photos up to about 200 pixels wide: takes the copy with a quarter of the data. */
  small?: boolean;
} & Pick<React.ComponentProps<"img">, "srcSet" | "sizes">) {
  if (!src) {
    return (
      <span aria-hidden className={`grid place-items-center bg-tomato-soft text-tomato/45 ${className}`}>
        <svg viewBox="0 0 48 48" fill="none" stroke="currentColor" strokeWidth="2" className="size-2/5 max-h-20">
          <circle cx="24" cy="24" r="13" /><circle cx="24" cy="24" r="8" />
          <path d="M5 10v8a3 3 0 0 0 6 0v-8M8 10v28M43 38V10c-4 2-5 8-4 14h4" strokeLinecap="round" />
        </svg>
      </span>
    );
  }
  // The files already have the right size and format, and next/image writes inline styles, which our policy blocks.
  return (
    // eslint-disable-next-line @next/next/no-img-element
    <img
      src={small ? src.replace("/food/", "/food/small/") : src}
      {...sizes}
      alt=""
      width={640}
      height={480}
      loading={first ? "eager" : "lazy"}
      fetchPriority={first ? "high" : "auto"}
      decoding="async"
      className={`bg-line object-cover outline -outline-offset-1 outline-ink/8 ${className}`}
    />
  );
}
