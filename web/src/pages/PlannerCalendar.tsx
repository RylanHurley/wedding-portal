import { Link, useLoaderData } from "react-router";
import type { MonthPage } from "../types.ts";
import { Month } from "./Month.tsx";
import { PlannerPage } from "./PlannerPage.tsx";

export function PlannerCalendar() {
  return (
    <PlannerPage title="Calendar" wide>
      <nav className="views" aria-label="To-dos">
        <Link to="/planner">List</Link><Link to="/planner/calendar" aria-current="page">Calendar</Link>
      </nav>
      <Month page={useLoaderData<MonthPage>()} planner />
    </PlannerPage>
  );
}
