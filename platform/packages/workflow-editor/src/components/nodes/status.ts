import { STATUS_COLORS } from "../../utils/executionStatus";

/** Border color for a node based on its execution status, falling back to its design default. */
export function statusBorder(status: string | undefined, fallback: string): string {
  return STATUS_COLORS[status ?? ""] ?? fallback;
}

/** Ring color for circular (start/end) nodes based on execution status. */
export function statusRing(status: string | undefined): string {
  return STATUS_COLORS[status ?? ""] ?? "transparent";
}
