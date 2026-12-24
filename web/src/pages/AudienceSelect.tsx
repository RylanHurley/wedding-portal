import type { ComponentProps } from "react";
import { AUDIENCES } from "../words.ts";

export function AudienceSelect(rest: ComponentProps<"select">) {
  return (
    <select name="audience" {...rest}>
      {Object.entries(AUDIENCES).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
    </select>
  );
}
