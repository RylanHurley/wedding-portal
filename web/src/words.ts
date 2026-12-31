// How dates, money and choices read on every page.

import type { Audience, ChecklistItem, Unit } from "./types.ts";

/** Days come as 2027-06-19. Reading them as UTC keeps the day the same wherever the phone is. */
function format(options: Intl.DateTimeFormatOptions) {
  const formatter = new Intl.DateTimeFormat("en-US", { ...options, timeZone: "UTC" });
  return (day: string) => formatter.format(new Date(day));
}

export const shortDay = format({ month: "short", day: "numeric" }); // Jun 19
export const longDay = format({ month: "long", day: "numeric" }); // June 19
export const shortDate = format({ month: "short", day: "numeric", year: "numeric" }); // Jun 19, 2027
export const longDate = format({ month: "long", day: "numeric", year: "numeric" }); // June 19, 2027
export const fullDate = format({ weekday: "long", month: "long", day: "numeric", year: "numeric" });
export const weekdayAndDay = format({ weekday: "short", month: "short", day: "numeric" }); // Sat, Jun 19
export const weekday = format({ weekday: "short" });
export const month = format({ month: "short" });

const dollars = new Intl.NumberFormat("en-US", { style: "currency", currency: "USD" });
export const money = (amount: string) => dollars.format(Number(amount));

/** 1 question, 2 questions. */
export const counted = (number: number, what: string) => `${number} ${what}${number === 1 ? "" : "s"}`;

export const AUDIENCES: Record<Audience, string> = { COUPLE: "The couple", PLANNER: "Only me" };
export const UNITS: Record<Unit, string> = { DAYS: "days", WEEKS: "weeks", MONTHS: "months" };

export function when({ amount, unit }: ChecklistItem): string {
  if (!amount || !unit) return "Any time";
  return `${amount} ${amount === 1 ? UNITS[unit].slice(0, -1) : UNITS[unit]} before`;
}

export const FILE_PROBLEMS = {
  EMPTY: "That file is empty. Pick another one.",
  TOO_BIG: "That file is over 25 MB. Try a smaller version.",
};
