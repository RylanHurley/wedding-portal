import { Form, Link, useLoaderData, useSearchParams } from "react-router";
import type { SearchResult } from "../types.ts";
import { PlannerPage } from "./PlannerPage.tsx";

export function SearchBox({ text = "" }: { text?: string }) {
  return (
    <Form action="/planner/search" className="line two search" role="search">
      <div>
        <label htmlFor="q">Search every wedding</label>
        <input
          id="q"
          name="q"
          type="search"
          maxLength={200}
          key={text}
          defaultValue={text}
          placeholder="File, document, note or to-do"
        />
      </div>
      <button>Search</button>
    </Form>
  );
}

export function Search() {
  const results = useLoaderData<SearchResult[]>();
  const text = useSearchParams()[0].get("q") ?? "";
  return (
    <PlannerPage title="Search">
      <p className="narrow"><Link to="/planner">All weddings</Link></p>
      <h1>Search</h1>
      <SearchBox text={text} />
      {text && results.length === 0 && <p>Nothing matches. Try fewer letters.</p>}
      {results.length > 0 && (
        <ul className="rows docs">
          {results.map((result) => (
            <li key={`${result.kind} ${result.id}`}>
              <Found result={result} />
              <span>{result.weddingName}</span>
              <span>{result.kind}</span>
            </li>
          ))}
        </ul>
      )}
    </PlannerPage>
  );
}

function Found({ result }: { result: SearchResult }) {
  const wedding = `/planner/weddings/${result.weddingId}`;
  if (result.kind === "File") return <a href={`${wedding}/files/${result.id}`}>{result.title}</a>;
  const places: Record<string, string> = {
    Document: `/documents/${result.id}`,
    Link: "#links",
    "Private note": "#notes",
    Question: "#questions",
    "To-do": "#todo",
  };
  return <Link to={wedding + (places[result.kind] ?? "")}>{result.title}</Link>;
}
