import { type ReactNode, useEffect, useLayoutEffect, useRef } from "react";
import { Link, useRouteLoaderData } from "react-router";
import { leaveTo, post } from "./api.ts";
import { SaveForm } from "./SaveForm.tsx";
import type { Me } from "./types.ts";
import { mayLeave } from "./unsaved.ts";

export const useMe = () => useRouteLoaderData("site") as Me;

interface Props {
  title: string;
  /** The couple's side looks like the wedding stationery on the public website. */
  paper?: boolean;
  /** The bar at the top with the business name and "Sign out". */
  bar?: boolean;
  /** The class of the middle part. */
  kind: string;
  /** Shown between the bar and the middle part. */
  above?: ReactNode;
  /** Shown to the left of the middle part, on screens with room for it. */
  beside?: ReactNode;
  children: ReactNode;
}

export function Page({ title, paper = false, bar = false, kind, above, beside, children }: Props) {
  const main = useRef<HTMLElement>(null);

  useLayoutEffect(() => {
    document.body.className = paper ? "paper" : "";
  }, [paper]);

  // Moving to another page puts screen readers at the start of it, like a normal page load would.
  useEffect(() => {
    if (!main.current?.contains(document.activeElement)) main.current?.focus({ preventScroll: true });
  }, []);

  const middle = <main className={kind} ref={main} tabIndex={-1}>{children}</main>;
  return (
    <>
      <title>{title}</title>
      {paper && <meta name="theme-color" content="#2d0a13" />}
      {bar && <Bar />}
      {above}
      {beside ? <div className="desk">{beside}{middle}</div> : middle}
    </>
  );
}

function Bar() {
  const me = useMe();
  return (
    <header className="bar">
      {/* The public website isn't one of these pages, so the browser has to go there itself. */}
      <a href="/" onClick={(event) => !mayLeave() && event.preventDefault()}>{me.businessName}</a>
      {me.role === "PLANNER" ? <Link to="/planner">Weddings</Link> : <Link to="/weddings">Your wedding</Link>}
      <SaveForm send={async () => (mayLeave() ? post("/api/logout").then(() => leaveTo("/")) : undefined)}>
        <button className="quiet">Sign out</button>
      </SaveForm>
    </header>
  );
}

export function SignOutEverywhere({ button }: { button: string }) {
  return (
    <>
      <p>This signs you out on every device, including this one.</p>
      <SaveForm send={() => post("/api/sign-out-everywhere").then(() => leaveTo("/login"))}>
        <button className={button}>Sign out everywhere</button>
      </SaveForm>
    </>
  );
}
