import { Link, useLoaderData } from "react-router";
import { Page } from "../Page.tsx";
import type { MyWedding } from "../types.ts";
import { longDate } from "../words.ts";

/** Only for someone in more than one wedding. */
export function Weddings() {
  const weddings = useLoaderData<MyWedding[]>();
  return (
    <Page title="Your weddings" paper bar kind="center">
      <h1>Your weddings</h1>
      <ul className="cards">
        {weddings.map((wedding) => (
          <li key={wedding.id}>
            <Link to={`/weddings/${wedding.id}`}>
              <strong>{wedding.name}</strong>
              {wedding.weddingDate && <span>{longDate(wedding.weddingDate)}</span>}
            </Link>
          </li>
        ))}
      </ul>
      <p><Link to="/join">Enter another code</Link></p>
    </Page>
  );
}
