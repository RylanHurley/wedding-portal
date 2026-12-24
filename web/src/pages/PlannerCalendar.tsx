import { Link, useLoaderData } from "react-router";
import { Page } from "../Page.tsx";
import type { MonthPage } from "../types.ts";
import { Month } from "./Month.tsx";

export function PlannerCalendar() {
  return (
    <Page title="Calendar" bar kind="work wide">
      <nav className="views" aria-label="To-dos">
        <Link to="/planner">List</Link><Link to="/planner/calendar" aria-current="page">Calendar</Link>
      </nav>
      <Month page={useLoaderData<MonthPage>()} planner />
    </Page>
  );
}
