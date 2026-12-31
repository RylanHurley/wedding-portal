import { useMemo, useState } from "react";
import {
  isRouteErrorResponse,
  type LoaderFunctionArgs,
  Outlet,
  redirect,
  redirectDocument,
  type RouteObject,
  ScrollRestoration,
  useLocation,
  useNavigation,
  useRouteError,
} from "react-router";
import { get, getMe, Problem } from "./api.ts";
import { Account } from "./pages/Account.tsx";
import { Checklist } from "./pages/Checklist.tsx";
import { CoupleCalendar } from "./pages/CoupleCalendar.tsx";
import { CoupleDocument } from "./pages/CoupleDocument.tsx";
import { CoupleWedding } from "./pages/CoupleWedding.tsx";
import { Join } from "./pages/Join.tsx";
import { Login } from "./pages/Login.tsx";
import { LoginCode } from "./pages/LoginCode.tsx";
import { PlannerCalendar } from "./pages/PlannerCalendar.tsx";
import { PlannerDocument } from "./pages/PlannerDocument.tsx";
import { PlannerHome } from "./pages/PlannerHome.tsx";
import { PlannerWedding } from "./pages/PlannerWedding.tsx";
import { Search } from "./pages/Search.tsx";
import { DidNotLoad, NotAvailable } from "./pages/NotAvailable.tsx";
import { Website } from "./pages/Website.tsx";
import { Weddings } from "./pages/Weddings.tsx";
import { Trouble } from "./SaveForm.tsx";
import type { MyWedding } from "./types.ts";
import { useAskBeforeLeaving } from "./unsaved.ts";

/** A page's data has the same address as the page, with /api in front. */
async function load({ request }: Pick<LoaderFunctionArgs, "request">): Promise<unknown> {
  const { pathname, search } = new URL(request.url);
  try {
    return await get(`/api${pathname}${search}`, request.signal);
  } catch (e) {
    if (e instanceof Problem && e.status === 401) throw redirectDocument("/login");
    if (e instanceof Problem && e.kind === "START_OVER") throw redirect(pathname === "/login/code" ? "/login" : "/join");
    throw e;
  }
}

async function login({ request }: LoaderFunctionArgs) {
  const me = await getMe(request.signal);
  return me.role ? redirectDocument("/home") : null;
}

async function join({ request }: LoaderFunctionArgs) {
  const me = await getMe(request.signal);
  return me.role === "PLANNER" ? redirect("/planner") : null;
}

/** Almost everyone has one wedding, so go straight to it. */
async function weddings(args: LoaderFunctionArgs) {
  const mine = (await load(args)) as MyWedding[];
  const [first] = mine;
  if (!first) return redirect("/join");
  return mine.length === 1 ? redirect(`/weddings/${first.id}`) : mine;
}

export const routes: RouteObject[] = [
  {
    id: "site",
    loader: ({ request }) => getMe(request.signal),
    element: <Site />,
    errorElement: <Failed />,
    hydrateFallbackElement: <Loading />,
    children: [
      {
        errorElement: <Failed />,
        children: [
          { path: "/login", loader: login, element: <Login /> },
          { path: "/login/code", loader: load, element: <LoginCode /> },
          { path: "/join", loader: join, element: <Join /> },
          { path: "/join/account", loader: load, element: <Account /> },
          { path: "/weddings", loader: weddings, element: <Weddings /> },
          ...couplePages("/weddings/:wedding"),
          {
            // The list of weddings next to each of these pages. Always asked for again, so a new wedding is on it.
            id: "planner",
            loader: ({ request }) => load({ request: new Request(new URL("/planner/weddings", request.url), request) }),
            shouldRevalidate: () => true,
            children: [
              { path: "/planner", loader: load, element: <PlannerHome /> },
              { path: "/planner/search", loader: load, element: <Search /> },
              { path: "/planner/calendar", loader: load, element: <PlannerCalendar /> },
              { path: "/planner/checklist", loader: load, element: <Checklist /> },
              { path: "/planner/website", loader: load, element: <Website /> },
              { path: "/planner/weddings/:wedding", loader: load, element: <PlannerWedding /> },
              { path: "/planner/weddings/:wedding/documents/:document", loader: load, element: <PlannerDocument /> },
            ],
          },
          ...couplePages("/planner/weddings/:wedding/preview"),
          { path: "*", element: <NotAvailable /> },
        ],
      },
    ],
  },
];

/** The planner's preview is these same pages at another address, so it can't show her anything different. */
function couplePages(base: string): RouteObject[] {
  return [
    { path: base, loader: load, element: <CoupleWedding /> },
    { path: `${base}/calendar`, loader: load, element: <CoupleCalendar /> },
    { path: `${base}/documents/:document`, loader: load, element: <CoupleDocument /> },
  ];
}

function Site() {
  const [trouble, setTrouble] = useState<string | null>(null);
  const navigation = useNavigation();
  // Every page starts fresh, so nothing typed or said on one shows up on the next.
  const { pathname } = useLocation();
  useAskBeforeLeaving();
  return (
    <Trouble value={useMemo(() => setTrouble, [])}>
      {navigation.state !== "idle" && <Loading />}
      <Outlet key={pathname} />
      {trouble && <p className="problem trouble" role="alert">{trouble}</p>}
      <ScrollRestoration />
    </Trouble>
  );
}

function Loading() {
  return <div className="loading" role="status" aria-label="Loading" />;
}

function Failed() {
  const error = useRouteError();
  const refused = error instanceof Problem || isRouteErrorResponse(error);
  return refused && error.status < 500 ? <NotAvailable /> : <DidNotLoad />;
}
