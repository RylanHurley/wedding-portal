import { Link, useLoaderData } from "react-router";
import { put } from "../api.ts";
import { SignOutEverywhere } from "../Page.tsx";
import { SaveForm } from "../SaveForm.tsx";
import type { CoupleTask, CoupleWedding as Wedding, Invitation, Payment } from "../types.ts";
import { longDay, money, shortDay, weekdayAndDay } from "../words.ts";
import { CouplePage, useBase } from "./CouplePage.tsx";

export function CoupleWedding() {
  const wedding = useLoaderData<Wedding>();
  const { preview, base } = useBase();
  const { tasks, later, finished, documents, files, pictures, links, payments } = wedding;
  const toAgree = documents.filter((document) => document.needsYourOk);
  const noTasks = tasks.length + later.length + finished.length === 0;
  const nothing = noTasks && [documents, files, pictures, links, payments].every((list) => list.length === 0);
  return (
    <CouplePage title={wedding.name} kind="suite" previewOf={wedding.previewOf}>
      <Card invitation={wedding.invitation} done={finished.length} all={tasks.length + later.length + finished.length} />

      {!(noTasks && toAgree.length === 0) && (
        <section>
          <h2>Next up for you</h2>
          {tasks.length + toAgree.length === 0 ? (
            <p>You're all caught up for now.</p>
          ) : (
            <ul className="todo">
              {toAgree.map((document) => (
                <li key={document.id}>
                  <span className="dot" aria-hidden="true">!</span>
                  <div><strong>{document.title}</strong><span>Read it and agree</span></div>
                  <Link className="button small" to={`${base}/documents/${document.id}`} aria-label={`Review ${document.title}`}>
                    Review
                  </Link>
                </li>
              ))}
              {tasks.map((task) => (
                <li key={task.id}>
                  <Tick task={task} />
                  <div><strong>{task.title}</strong>{task.dueDate && <span>Due {weekdayAndDay(task.dueDate)}</span>}</div>
                  {task.late && <span className="chip">Late</span>}
                </li>
              ))}
            </ul>
          )}
          {tasks.length + later.length > 0 && (
            <p className="note"><Link to={`${base}/calendar`}>See your to-dos on a calendar</Link></p>
          )}
          {later.length > 0 && (
            <details>
              <summary>Later ({later.length})</summary>
              <ul className="todo">
                {later.map((task) => (
                  <li key={task.id}>
                    <Tick task={task} />
                    <div>
                      <strong>{task.title}</strong>
                      <span>{task.dueDate ? `Due ${weekdayAndDay(task.dueDate)}` : "Any time"}</span>
                    </div>
                  </li>
                ))}
              </ul>
            </details>
          )}
          {finished.length > 0 && (
            <details>
              <summary>Finished ({finished.length})</summary>
              <ul className="todo">
                {finished.map((task) => (
                  <li key={task.id} className="done"><Tick task={task} /><div><strong>{task.title}</strong></div></li>
                ))}
              </ul>
            </details>
          )}
        </section>
      )}

      {documents.length + files.length > 0 && (
        <section>
          <h2>From your planner</h2>
          <ul className="cards">
            {documents.map((document) => (
              <li key={document.id}>
                <Link to={`${base}/documents/${document.id}`}>
                  <strong>{document.title}</strong>
                  <span>Updated {longDay(document.updatedOn)}</span>
                  {document.needsYourOk && <span className="chip">Needs your OK</span>}
                </Link>
              </li>
            ))}
            {files.map((file) => (
              <li key={file.id}>
                <a href={`${base}/files/${file.id}`}><strong>{file.name}</strong><span>{file.size}</span></a>
              </li>
            ))}
          </ul>
        </section>
      )}

      {pictures.length + links.length > 0 && (
        <section>
          <h2>Your mood board</h2>
          {pictures.length > 0 && (
            <ul className="mood">
              {pictures.map((picture) => (
                <li key={picture.id}>
                  <a href={`${base}/files/${picture.id}`}>
                    <img src={`${base}/files/${picture.id}`} alt={picture.name} loading="lazy" />
                  </a>
                </li>
              ))}
            </ul>
          )}
          {links.map((link) => (
            <p key={link.id}><a href={link.url} target="_blank" rel="noopener noreferrer">{link.title} ↗</a></p>
          ))}
        </section>
      )}

      {payments.length > 0 && (
        <section>
          <h2>Payments</h2>
          <ul className="money">
            {payments.map((payment) => (
              <li key={payment.id}>
                <div><strong>{payment.title}</strong><span>{status(payment)}</span></div>
                <b>{money(payment.amount)}</b>
              </li>
            ))}
          </ul>
        </section>
      )}

      {nothing && <p className="empty">Your planner will share plans and documents here.</p>}
      {!preview && (
        <details className="note">
          <summary>Lost your phone?</summary>
          <SignOutEverywhere button="second" />
        </details>
      )}
    </CouplePage>
  );
}

/** Worded like a printed invitation. */
function Card({ invitation, done, all }: { invitation: Invitation; done: number; all: number }) {
  const { first, second, day, year, place, daysToGo } = invitation;
  return (
    <section className="invite">
      <p className="label">The wedding of</p>
      <h1 className="names">
        <span>{first}</span>
        {second && <> <span className="amp">&amp;</span> <span>{second}</span></>}
      </h1>
      {day && <p className="formal"><span>{day}</span><br /><span>{year}</span></p>}
      {place && <p className="place">{place}</p>}
      {daysToGo !== null && daysToGo > 0 && (
        <p className="count"><b>{daysToGo}</b> <span>{daysToGo === 1 ? "day to go" : "days to go"}</span></p>
      )}
      {daysToGo === 0 && <p className="today">Today's the day</p>}
      {all > 0 && (
        <div className="progress">
          <progress max={all} value={done} aria-labelledby="progress" />
          <p id="progress">{done} of {all} of your to-dos done</p>
        </div>
      )}
    </section>
  );
}

function Tick({ task }: { task: CoupleTask }) {
  const { preview, base } = useBase();
  return (
    <SaveForm send={() => put(`/api${base}/tasks/${task.id}/done`, { done: !task.done })}>
      <button className="tick" disabled={preview} aria-label={`Mark ${task.done ? "not done" : "done"}: ${task.title}`}>
        {task.done && "✓"}
      </button>
    </SaveForm>
  );
}

function status(payment: Payment): string {
  if (payment.receivedOn) return `Received ${shortDay(payment.receivedOn)}`;
  return payment.dueDate ? `Due ${shortDay(payment.dueDate)}` : "Not received yet";
}
