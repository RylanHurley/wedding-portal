import { Link, useLoaderData } from "react-router";
import type { CoupleCalendar as Calendar } from "../types.ts";
import { CouplePage, useBase } from "./CouplePage.tsx";
import { Month } from "./Month.tsx";

export function CoupleCalendar() {
  const { month, previewOf } = useLoaderData<Calendar>();
  const { base } = useBase();
  return (
    <CouplePage title="Calendar" kind="work" previewOf={previewOf}>
      <nav className="views" aria-label="Your to-dos">
        <Link to={base}>List</Link><Link to={`${base}/calendar`} aria-current="page">Calendar</Link>
      </nav>
      <Month page={month} planner={false} />
    </CouplePage>
  );
}
