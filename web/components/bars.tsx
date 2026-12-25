import Link from "next/link";

type Row = { key: string; name: string; value: number; href?: string };

/** Compares amounts. One colour, because the names already say what each bar is. */
export function Bars({ rows, label }: { rows: Row[]; label: string }) {
  const most = Math.max(1, ...rows.map((row) => row.value));
  return (
    <ul aria-label={label} className="grid">
      {rows.map(({ key, name, value, href }) => {
        const content = (
          <>
            <span>{name}</span>
            {/* The free space on the right is for the number behind the longest bar, so no bar has to be cut. */}
            <span className="flex items-center pr-14">
              <span
                className="h-4 shrink-0 rounded-r-sm bg-edge transition-[width,background-color] duration-500 group-hover:bg-tomato"
                style={{ width: `${(value / most) * 100}%` }}
              />
              <span className="number pl-2 font-semibold">{value}</span>
            </span>
          </>
        );
        const layout = "grid min-h-11 grid-cols-[7rem_1fr] items-center gap-3 sm:grid-cols-[14rem_1fr]";
        return (
          <li key={key}>
            {href ? <Link href={href} className={`group ${layout} hover:text-tomato`}>{content}</Link> : <div className={layout}>{content}</div>}
          </li>
        );
      })}
    </ul>
  );
}
