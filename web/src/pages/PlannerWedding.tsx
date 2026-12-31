import { Fragment } from "react";
import { Link, useLoaderData } from "react-router";
import { post, put } from "../api.ts";
import { SaveForm, typed } from "../SaveForm.tsx";
import type { PlannerTask, PlannerWedding as Wedding } from "../types.ts";
import { fullDate } from "../words.ts";
import { PlannerPage } from "./PlannerPage.tsx";
import { Couple, Documents, Files, Links, Notes, Payments, Questions, TurnedAway } from "./PlannerSections.tsx";
import { TaskRow, typedTask, WhoDoesIt } from "./TaskRow.tsx";

export function PlannerWedding() {
  const wedding = useLoaderData<Wedding>();
  const path = `/api/planner/weddings/${wedding.id}`;
  return (
    <PlannerPage title={wedding.name}>
      <p className="narrow"><Link to="/planner">All weddings</Link></p>
      <h1>{wedding.name}</h1>
      <p>{wedding.weddingDate ? fullDate(wedding.weddingDate) : "No date yet"}</p>
      {wedding.place && <p>{wedding.place}</p>}
      {wedding.turnedAway && <TurnedAway wedding={wedding} />}
      <p><Link className="button second" to={`/planner/weddings/${wedding.id}/preview`}>See it as the couple</Link></p>
      <details key={fresh(wedding.name, wedding.weddingDate, wedding.place)}>
        <summary>Edit names, date or place</summary>
        <SaveForm
          className="panel note-form"
          send={(form) =>
            put(path, { name: typed(form, "name"), date: typed(form, "date"), place: typed(form, "place") })
          }
        >
          <div><label htmlFor="name">Names</label><input id="name" name="name" maxLength={120} defaultValue={wedding.name} required /></div>
          <div><label htmlFor="date">Date</label><input id="date" name="date" type="date" defaultValue={wedding.weddingDate ?? ""} /></div>
          <div><label htmlFor="place">Place and time</label><input id="place" name="place" maxLength={200} defaultValue={wedding.place ?? ""} /></div>
          <div className="actions"><button>Save</button></div>
        </SaveForm>
      </details>

      <nav className="jump">
        {[
          ["todo", "To do"],
          ["questions", "Questions"],
          ["documents", "Documents"],
          ["files", "Files"],
          ["links", "Links"],
          ["payments", "Payments"],
          ["notes", "Private notes"],
          ["people", "The couple"],
        ].map(([id, name]) => <Link key={id} to={`#${id}`}>{name}</Link>)}
      </nav>

      <section id="todo">
        <h2>To do</h2>
        {wedding.tasks.length === 0 ? <p>Nothing due in the next month.</p> : <Tasks tasks={wedding.tasks} />}
        {wedding.later.length > 0 && (
          <details>
            <summary>Later, or no date yet ({wedding.later.length})</summary>
            <Tasks tasks={wedding.later} />
          </details>
        )}
        {wedding.finished.length > 0 && (
          <details>
            <summary>Finished ({wedding.finished.length})</summary>
            <Tasks tasks={wedding.finished} />
          </details>
        )}
        <SaveForm className="line tasks" adds send={(form) => post(`${path}/tasks`, typedTask(form))}>
          <div><label htmlFor="task">New to-do</label><input id="task" name="title" maxLength={200} required /></div>
          <div><label htmlFor="due">Due</label><input id="due" name="due" type="date" /></div>
          <div><WhoDoesIt id="whose" /></div>
          <button>Add</button>
        </SaveForm>
      </section>

      <Questions wedding={wedding} />
      <Documents wedding={wedding} />
      <Files wedding={wedding} />
      <Links wedding={wedding} />
      <Payments wedding={wedding} />
      <Notes wedding={wedding} />
      <Couple wedding={wedding} />
    </PlannerPage>
  );
}

function Tasks({ tasks }: { tasks: PlannerTask[] }) {
  return (
    <ul className="rows todo">
      {tasks.map((task) => <Fragment key={fresh(task)}><TaskRow task={task} /></Fragment>)}
    </ul>
  );
}

/** As a key: once something was changed, its edit boxes start over with what was saved. */
export const fresh = (...saved: unknown[]) => JSON.stringify(saved);
