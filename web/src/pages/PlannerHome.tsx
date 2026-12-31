import { Link, useLoaderData, useNavigate } from "react-router";
import { post, put } from "../api.ts";
import { Page, SignOutEverywhere } from "../Page.tsx";
import { SaveForm, typed } from "../SaveForm.tsx";
import type { Made, PlannerHome as Home } from "../types.ts";
import { shortDate } from "../words.ts";
import { TurnedAway } from "./PlannerSections.tsx";
import { SearchBox } from "./Search.tsx";
import { Due } from "./TaskRow.tsx";

export function PlannerHome() {
  const { tasks, weddings } = useLoaderData<Home>();
  const navigate = useNavigate();
  return (
    <Page title="Weddings" bar kind="work">
      {weddings.filter((wedding) => wedding.turnedAway).map((wedding) => <TurnedAway key={wedding.id} wedding={wedding} />)}
      <SearchBox />

      <h1>To do</h1>
      <nav className="views" aria-label="To-dos">
        <Link to="/planner" aria-current="page">List</Link><Link to="/planner/calendar">Calendar</Link>
      </nav>
      {tasks.length === 0 ? (
        <p>Nothing due in the next month.</p>
      ) : (
        <ul className="rows todo">
          {tasks.map((task) => (
            <li key={task.id}>
              <SaveForm send={() => put(`/api/planner/weddings/${task.weddingId}/tasks/${task.id}/done`, { done: true })}>
                <button className="tick" aria-label={`Mark done: ${task.title}`} />
              </SaveForm>
              <div className="who">
                <strong>{task.title}</strong>
                <Link to={`/planner/weddings/${task.weddingId}`}>{task.weddingName}</Link>
              </div>
              <Due task={task} />
              <span>{task.forCouple ? "Waiting on couple" : "You"}</span>
            </li>
          ))}
        </ul>
      )}

      <h2 className="title">Weddings</h2>
      {weddings.length === 0 ? (
        <p>No weddings yet. Add your first one below.</p>
      ) : (
        <ul className="rows">
          {weddings.map((wedding) => (
            <li key={wedding.id}>
              <Link to={`/planner/weddings/${wedding.id}`}>{wedding.name}</Link>
              <span>{wedding.weddingDate ? shortDate(wedding.weddingDate) : "No date yet"}</span>
              <span>{wedding.people === 0 ? "Nobody joined yet" : `${wedding.people} joined`}</span>
            </li>
          ))}
        </ul>
      )}
      <section className="panel">
        <h2>New wedding</h2>
        <SaveForm
          className="line"
          send={async (form) => {
            const wedding = { name: typed(form, "name"), date: typed(form, "date") };
            const { id } = await post<Made>("/api/planner/weddings", wedding);
            await navigate(`/planner/weddings/${id}`);
          }}
        >
          <div>
            <label htmlFor="name">Names</label>
            <input id="name" name="name" placeholder="Sofia & James" maxLength={120} required />
          </div>
          <div><label htmlFor="date">Date (if set)</label><input id="date" name="date" type="date" /></div>
          <button>Add wedding</button>
        </SaveForm>
      </section>
      <p><Link to="/planner/checklist">Your checklist</Link> is what every new wedding starts with.</p>
      <p><Link to="/planner/website">Your website</Link> is what everyone else sees. Change the words, links and photo any time.</p>
      <p><a href="/planner/download">Download everything</a> as ordinary files, any time you want your own copy.</p>
      <details>
        <summary>Lost a phone or laptop?</summary>
        <SignOutEverywhere button="danger" />
      </details>
    </Page>
  );
}
