import { IconHelpCircle } from "@tabler/icons-react";
import { Popover } from "./Popover";

export function InfoTip({
  text,
  label = "More info",
  align = "start",
}: {
  text: string;
  label?: string;
  align?: "start" | "center" | "end";
}) {
  if (!text.trim()) return null;
  return (
    <Popover
      align={align}
      side="top"
      className="max-w-[260px] px-3 py-2 text-[12px] leading-[1.55]"
      trigger={
        <button
          type="button"
          aria-label={label}
          className="inline-flex min-h-5 min-w-5 items-center justify-center rounded-md align-middle transition-colors hover:bg-[var(--pi-hover)] hover:text-[var(--pi-ink)]"
          style={{ color: "var(--pi-ink-tertiary)" }}
        >
          <IconHelpCircle size={13.5} stroke={1.7} />
        </button>
      }
    >
      <div style={{ color: "var(--pi-ink-secondary)", textWrap: "pretty" }}>{text}</div>
    </Popover>
  );
}
