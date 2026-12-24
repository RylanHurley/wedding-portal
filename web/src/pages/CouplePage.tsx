import type { ReactNode } from "react";
import { Link, useLocation, useParams } from "react-router";
import { Page, useMe } from "../Page.tsx";

/** Where this wedding's pages live: the couple's own address, or the planner's preview of it. */
export function useBase() {
  const { wedding } = useParams();
  const preview = useLocation().pathname.startsWith("/planner/");
  return { preview, base: preview ? `/planner/weddings/${wedding}/preview` : `/weddings/${wedding}` };
}

interface Props {
  title: string;
  kind: string;
  /** The name of the person this preview follows. */
  previewOf: string | null;
  children: ReactNode;
}

export function CouplePage({ title, kind, previewOf, children }: Props) {
  const { wedding } = useParams();
  const isPlanner = useMe().role === "PLANNER";
  const banner = isPlanner && (
    <div className="preview" role="note">
      <p>
        <strong>Preview.</strong>{" "}
        <span>{previewOf ? `This is what ${previewOf} sees.` : "This is what the couple will see once they join."}</span>{" "}
        Buttons are off here.
      </p>
      <Link to={`/planner/weddings/${wedding}`}>Back to planning</Link>
    </div>
  );
  return <Page title={title} paper bar kind={kind} above={banner}>{children}</Page>;
}
