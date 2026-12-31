import { type CSSProperties, useCallback, useRef, useState } from "react";
import { Link, useLoaderData } from "react-router";
import { put } from "../api.ts";
import { SignOutEverywhere } from "../Page.tsx";
import { type Said, SaveForm, Says, typed } from "../SaveForm.tsx";
import type { CoupleTask, CoupleWedding as Wedding, Invitation, Payment, Question } from "../types.ts";
import { longDay, money, shortDate, weekdayAndDay } from "../words.ts";
import { CouplePage, useBase } from "./CouplePage.tsx";
import { Envelope, wasOpened } from "./Envelope.tsx";
import { Answered } from "./PlannerSections.tsx";

export function CoupleWedding() {
  const wedding = useLoaderData<Wedding>();
  const { preview, base } = useBase();
  // The planner looks at this page all day, so there is no envelope in her preview.
  const [sealed, setSealed] = useState(() => !preview && !wasOpened());
  const open = useCallback(() => setSealed(false), []);
  const { tasks, later, finished, questions, documents, files, pictures, links, payments, plannerPhone } = wedding;
  const toAgree = documents.filter((document) => document.needsYourOk);
  const all = tasks.length + later.length + finished.length;
  const noTasks = all === 0;
  const waiting = questions.some((question) => question.answer === null);
  const nothing = noTasks && [questions, documents, files, pictures, links, payments].every((list) => list.length === 0);
  return (
    <CouplePage title={wedding.name} kind="suite" previewOf={wedding.previewOf}>
      {sealed && <Envelope invitation={wedding.invitation} onOpen={open} />}
      <Card invitation={wedding.invitation} />

      <div className="pages">
        {questions.length > 0 && <Questions questions={questions} />}
        {!(noTasks && toAgree.length === 0) && (
          <section className="card">
            <h2>Next up for you</h2>
            {all > 0 && (
              <div className="progress">
                <progress max={all} value={finished.length} aria-labelledby="progress" />
                <p id="progress">{finished.length} of {all} of your to-dos done</p>
              </div>
            )}
            {tasks.length + toAgree.length === 0 ? (
              <p>{waiting ? "Nothing else is due soon." : "You're all caught up for now."}</p>
            ) : (
              <ul className="todo">
                {toAgree.map((document) => (
                  <li key={document.id}>
                    <span className="wax" aria-hidden="true" />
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
              <p><Link to={`${base}/calendar`}>See your to-dos on a calendar</Link></p>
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
          <section className="card">
            <h2>Payments</h2>
            <ul className="money">
              {payments.map((payment) => (
                <li key={payment.id}>
                  <div>
                    <strong>{payment.title}</strong>
                    <span className={payment.receivedOn ? "stamp" : undefined}>{status(payment)}</span>
                  </div>
                  <b>{money(payment.amount)}</b>
                </li>
              ))}
            </ul>
          </section>
        )}

        {plannerPhone && (
          <p>Call or text your planner: <a href={`tel:${plannerPhone.replace(/[^0-9+]/g, "")}`}>{plannerPhone}</a></p>
        )}
        {nothing && <p className="card empty">Your planner will share plans and documents here.</p>}
        {!preview && (
          <div className="not-in-preview">
            <button className="quiet" onClick={() => setSealed(true)}>Seal the envelope again</button>
            <details className="note">
              <summary>Lost your phone?</summary>
              <SignOutEverywhere button="second" />
            </details>
          </div>
        )}
      </div>
    </CouplePage>
  );
}

function Questions({ questions }: { questions: Question[] }) {
  const [said, say] = useState<Said | null>(null);
  const waiting = questions.filter((question) => question.answer === null);
  const answered = questions.filter((question) => question.answer !== null);
  return (
    <section className="card">
      <h2>Questions from your planner</h2>
      <Says said={said} />
      {waiting.map((question) => (
        <div key={question.id} className="question"><AnswerForm question={question} say={say} /></div>
      ))}
      {answered.length > 0 && (
        <details>
          <summary>Answered ({answered.length})</summary>
          {answered.map((question) => (
            <div key={`${question.id} ${question.answer}`} className="question">
              <strong>{question.words}</strong>
              <Answered question={question} />
              <details>
                <summary aria-label={`Change your answer: ${question.words}`}>Change your answer</summary>
                <AnswerForm question={question} say={say} />
              </details>
            </div>
          ))}
        </details>
      )}
    </section>
  );
}

function AnswerForm({ question, say }: { question: Question; say: (said: Said | null) => void }) {
  const { preview, base } = useBase();
  const wrote = useRef("");
  const first = question.answer === null;
  return (
    <SaveForm
      className="note-form"
      say={say}
      problems={{
        // What they typed goes away with the box, so give it back to them.
        ANSWERED: () => `Someone else answered that first. It's under Answered. You wrote: "${wrote.current}"`,
      }}
      send={async (form) => {
        wrote.current = typed(form, "answer");
        const answer = { answer: wrote.current, insteadOf: question.answer };
        await put(`/api${base}/questions/${question.id}/answer`, answer);
        return "Saved. Your planner can see it.";
      }}
    >
      <label htmlFor={question.id}>{first ? question.words : "New answer"}</label>
      <textarea id={question.id} name="answer" rows={3} maxLength={10_000} required disabled={preview} defaultValue={question.answer ?? ""} />
      <div className="actions"><button className="button small" disabled={preview}>{first ? "Send answer" : "Save"}</button></div>
    </SaveForm>
  );
}

/** Worded like a printed invitation. */
function Card({ invitation }: { invitation: Invitation }) {
  const { first, second, day, year, place, daysToGo } = invitation;
  // Script letters can't be split between lines, so the longest line decides how big the names can be.
  const lines = [first, second ?? ""].flatMap(linesOf);
  const size = { "--lines": lines.length, "--letters": Math.max(5, ...lines.map((line) => line.length)) };
  return (
    <section className="invite">
      <div className="face">
        <span className="flowers" aria-hidden="true" />
        <div className="said">
          <p className="of">The wedding of</p>
          <h1 className="names" style={size as CSSProperties}>
            <span>{first}</span>
            {second && <> <span className="amp">&amp;</span> <span>{second}</span></>}
          </h1>
          {day && <p className="formal"><span>{day}</span><br /><span>{year}</span></p>}
          {place && <p className="place">{place}</p>}
        </div>
        {daysToGo !== null && daysToGo > 0 && (
          <p className="ribbon"><b>{daysToGo}</b> <span>{daysToGo === 1 ? "day to go" : "days to go"}</span></p>
        )}
        {daysToGo === 0 && <p className="ribbon today">Today's the day</p>}
      </div>
    </section>
  );
}

/** A first and last name share a line if they are short enough. Otherwise each word gets its own. */
function linesOf(name: string): string[] {
  return name.length <= 12 ? [name] : name.split(/\s+/);
}

function Tick({ task }: { task: CoupleTask }) {
  const { preview, base } = useBase();
  return (
    <SaveForm send={() => put(`/api${base}/tasks/${task.id}/done`, { done: !task.done })}>
      <button className="tick" disabled={preview} aria-label={`Mark ${task.done ? "not done" : "done"}: ${task.title}`}>
        <span><span aria-hidden="true">{task.done && "✓"}</span></span>
      </button>
    </SaveForm>
  );
}

function status(payment: Payment): string {
  if (payment.receivedOn) return `Received ${shortDate(payment.receivedOn)}`;
  return payment.dueDate ? `Due ${shortDate(payment.dueDate)}` : "Not received yet";
}
