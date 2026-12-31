import { type ReactNode, useLayoutEffect, useRef } from "react";
import { Link, NavLink, useParams, useRouteLoaderData } from "react-router";
import { Page } from "../Page.tsx";
import type { WeddingSummary } from "../types.ts";
import { counted, shortDate } from "../words.ts";

interface Props {
  title: string;
  /** Pages that need the whole width give up the list on an iPad held upright. */
  wide?: boolean;
  children: ReactNode;
}

/** The planner's own pages, with every wedding on the left where there is room for it. */
export function PlannerPage({ title, wide = false, children }: Props) {
  return <Page title={title} bar kind={wide ? "work wide" : "work"} beside={<Weddings />}>{children}</Page>;
}

function Weddings() {
  const weddings = useRouteLoaderData("planner") as WeddingSummary[];
  const { wedding: here } = useParams();
  const list = useRef<HTMLElement>(null);

  // A long list scrolls by itself, so bring the open wedding into view.
  useLayoutEffect(() => {
    const open = list.current?.querySelector<HTMLElement>("li [aria-current]");
    if (open) list.current!.scrollTop = open.offsetTop - list.current!.clientHeight / 2;
  }, [here]);

  return (
    <nav className="weddings" aria-label="Weddings and pages" ref={list}>
      <NavLink to="/planner" end>To do</NavLink>
      <NavLink to="/planner/calendar">Calendar</NavLink>
      <h2>Weddings</h2>
      <ul>
        {weddings.map((wedding) => (
          <li key={wedding.id}>
            <Link to={`/planner/weddings/${wedding.id}`} aria-current={wedding.id === here ? "page" : undefined}>
              <strong>{wedding.name}</strong>
              <span>{wedding.weddingDate ? shortDate(wedding.weddingDate) : "No date yet"}</span>
              {wedding.people === 0 && <span>Nobody joined yet</span>}
              {wedding.questionsWaiting > 0 && <span>{counted(wedding.questionsWaiting, "question")} waiting</span>}
            </Link>
          </li>
        ))}
      </ul>
      <Link className="button second" to="/planner#new">New wedding</Link>
      <NavLink to="/planner/checklist">Your checklist</NavLink>
      <NavLink to="/planner/website">Your website</NavLink>
    </nav>
  );
}
