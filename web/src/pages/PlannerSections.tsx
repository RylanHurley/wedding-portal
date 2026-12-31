import { useState } from "react";
import { Link, useNavigate } from "react-router";
import { post, put, remove, upload } from "../api.ts";
import { picked, type Said, SaveForm, Says, typed } from "../SaveForm.tsx";
import type { Made, Member, Payment, PlannerFile, PlannerWedding, Question } from "../types.ts";
import { AUDIENCES, FILE_PROBLEMS, money, shortDate, shortDay } from "../words.ts";
import { AudienceSelect } from "./AudienceSelect.tsx";

interface Props {
  wedding: PlannerWedding;
}

const pathOf = (wedding: Pick<PlannerWedding, "id">) => `/api/planner/weddings/${wedding.id}`;

export function Questions({ wedding }: Props) {
  return (
    <section id="questions">
      <h2>Questions for the couple</h2>
      <p>They answer on their page, and the answer stays here. The site doesn't message them about it.</p>
      {wedding.questions.length > 0 && (
        <ul className="rows questions">
          {wedding.questions.map((each) => (
            <li key={`${each.id} ${each.words} ${each.answer !== null}`}><Asked wedding={wedding} question={each} /></li>
          ))}
        </ul>
      )}
      <SaveForm className="note-form" adds send={(form) => post(`${pathOf(wedding)}/questions`, { words: typed(form, "words") })}>
        <label htmlFor="question">New question</label>
        <textarea id="question" name="words" rows={2} maxLength={2000} required />
        <div className="actions"><button>Ask</button></div>
      </SaveForm>
    </section>
  );
}

function Asked({ wedding, question }: Props & { question: Question }) {
  const [said, say] = useState<Said | null>(null);
  const path = `${pathOf(wedding)}/questions/${question.id}`;
  const waiting = question.answer === null;
  return (
    <>
      <strong>{question.words}</strong>
      {waiting ? <span>Waiting for an answer</span> : <Answered question={question} />}
      <Says said={said} />
      <details>
        <summary aria-label={`${waiting ? "Change or delete" : "Delete"}: ${question.words}`}>
          {waiting ? "Change or delete" : "Delete"}
        </summary>
        {!waiting && <p>This deletes their answer too.</p>}
        <SaveForm
          className="note-form"
          say={say}
          problems={{ ANSWERED: "They just answered this, so it can't be changed anymore." }}
          send={(form, button) => (button === "delete" ? remove(path) : put(path, { words: typed(form, "words") }))}
        >
          {waiting && (
            <textarea name="words" rows={2} aria-label="Question" maxLength={2000} required defaultValue={question.words} />
          )}
          <div className="actions">
            {waiting && <button>Save</button>}
            <button className={waiting ? "quiet" : "danger"} value="delete" formNoValidate>
              {waiting ? "Delete" : "Delete question and answer"}
            </button>
          </div>
        </SaveForm>
      </details>
    </>
  );
}

/** An answer looks the same to the couple and the planner. */
export function Answered({ question }: { question: Question }) {
  return (
    <>
      <p className="answer">{question.answer}</p>
      <span>{question.answeredBy ?? "The couple"}, {shortDay(question.answeredOn!)}</span>
    </>
  );
}

export function Documents({ wedding }: Props) {
  const navigate = useNavigate();
  return (
    <section id="documents">
      <h2>Documents</h2>
      <ul className="rows docs">
        {wedding.documents.map((document) => (
          <li key={document.id}>
            <Link to={`/planner/weddings/${wedding.id}/documents/${document.id}`}>{document.title}</Link>
            <span>{document.published ? AUDIENCES[document.audience] : "Only you, not published"}</span>
            {document.unpublishedChanges && <strong className="flag">Unpublished changes</strong>}
          </li>
        ))}
      </ul>
      <SaveForm
        className="line two"
        send={async (form) => {
          const { id } = await post<Made>(`${pathOf(wedding)}/documents`, { title: typed(form, "title") });
          await navigate(`/planner/weddings/${wedding.id}/documents/${id}`);
        }}
      >
        <div>
          <label htmlFor="document">New document</label>
          <input id="document" name="title" placeholder="Timeline" maxLength={200} required />
        </div>
        <button>Create</button>
      </SaveForm>
    </section>
  );
}

export function Files({ wedding }: Props) {
  const [said, say] = useState<Said | null>(null);
  return (
    <section id="files">
      <h2>Files</h2>
      <Says said={said} />
      <ul className="rows files">
        {wedding.files.map((file) => <FileRow key={JSON.stringify(file)} wedding={wedding} file={file} say={say} />)}
      </ul>
      <SaveForm
        className="line two"
        adds
        say={say}
        problems={FILE_PROBLEMS}
        send={async (form) => {
          await upload("POST", `${pathOf(wedding)}/files`, picked(form, "file"));
          return "Uploaded. Only you can see it until you pick who it's for.";
        }}
      >
        <div><label htmlFor="file">Add a file (up to 25 MB)</label><input id="file" name="file" type="file" required /></div>
        <button>Upload</button>
      </SaveForm>
    </section>
  );
}

function FileRow({ wedding, file, say }: Props & { file: PlannerFile; say: (said: Said | null) => void }) {
  const path = `${pathOf(wedding)}/files/${file.id}`;
  return (
    <li>
      <div className="who">
        <a href={`/planner/weddings/${wedding.id}/files/${file.id}`}>{file.name}</a>
        <span>{file.size}, {shortDay(file.uploadedOn)}</span>
      </div>
      <SaveForm className="share" say={say} send={(form) => put(path, { audience: typed(form, "audience") })}>
        <AudienceSelect defaultValue={file.audience} aria-label={`Who can see ${file.name}`} />
        <button className="second">Save</button>
      </SaveForm>
      <details>
        <summary>Replace or delete</summary>
        <SaveForm
          className="note-form"
          adds
          say={say}
          problems={FILE_PROBLEMS}
          send={async (form) => {
            await upload("PUT", `${path}/content`, picked(form, "file"));
            return "Replaced. Everyone it's shared with now gets the new one.";
          }}
        >
          <input type="file" name="file" aria-label={`New version of ${file.name}`} required />
          <button className="second">Replace</button>
        </SaveForm>
        <SaveForm say={say} send={() => remove(path)}><button className="danger">Delete for everyone</button></SaveForm>
      </details>
    </li>
  );
}

export function Links({ wedding }: Props) {
  const [said, say] = useState<Said | null>(null);
  return (
    <section id="links">
      <h2>Links</h2>
      <p>For things that live somewhere else, like a Canva mood board.</p>
      <Says said={said} />
      <ul className="rows docs">
        {wedding.links.map((link) => (
          <li key={link.id}>
            <a href={link.url} target="_blank" rel="noopener noreferrer">{link.title}</a>
            <span>{AUDIENCES[link.audience]}</span>
            <details>
              <summary aria-label={`Delete ${link.title}`}>Delete</summary>
              <SaveForm say={say} send={() => remove(`${pathOf(wedding)}/links/${link.id}`)}>
                <button className="danger">Delete link</button>
              </SaveForm>
            </details>
          </li>
        ))}
      </ul>
      <SaveForm
        className="line tasks"
        adds
        say={say}
        problems={{ BAD_LINK: "That link didn't work. Copy the whole address, starting with https://" }}
        send={(form) =>
          post(`${pathOf(wedding)}/links`, {
            title: typed(form, "title"),
            url: typed(form, "url"),
            audience: typed(form, "audience"),
          })
        }
      >
        <div><label htmlFor="link">New link</label><input id="link" name="title" maxLength={200} placeholder="Mood board" required /></div>
        <div><label htmlFor="url">Address</label><input id="url" name="url" type="url" maxLength={2000} placeholder="https://" required /></div>
        <div><label htmlFor="linkfor">Who sees it</label><AudienceSelect id="linkfor" /></div>
        <button>Add</button>
      </SaveForm>
    </section>
  );
}

export function Payments({ wedding }: Props) {
  return (
    <section id="payments">
      <h2>Payments</h2>
      <p>Only you and the couple see these. Tick one when the money arrives.</p>
      <ul className="rows todo">
        {wedding.payments.map((payment) => <PaymentRow key={JSON.stringify(payment)} wedding={wedding} payment={payment} />)}
      </ul>
      <SaveForm
        className="line tasks"
        adds
        send={(form) =>
          post(`${pathOf(wedding)}/payments`, {
            title: typed(form, "title"),
            amount: typed(form, "amount"),
            due: typed(form, "due"),
          })
        }
      >
        <div><label htmlFor="payment">New payment</label><input id="payment" name="title" maxLength={200} placeholder="Deposit" required /></div>
        <div><Amount id="amount" /></div>
        <div><label htmlFor="paydue">Due</label><input id="paydue" name="due" type="date" /></div>
        <button>Add</button>
      </SaveForm>
    </section>
  );
}

function PaymentRow({ wedding, payment }: Props & { payment: Payment }) {
  const path = `${pathOf(wedding)}/payments/${payment.id}`;
  const received = payment.receivedOn !== null;
  return (
    <li>
      <SaveForm send={() => put(`${path}/received`, { received: !received })}>
        <button className="tick" aria-label={`${received ? "Mark not received" : "Mark received"}: ${payment.title}`}>
          {received && "✓"}
        </button>
      </SaveForm>
      <strong>{payment.title}</strong>
      <span>{money(payment.amount)}</span>
      <span>
        {payment.receivedOn ? `Received ${shortDate(payment.receivedOn)}` : payment.dueDate && `Due ${shortDate(payment.dueDate)}`}{" "}
        {payment.late && <strong className="problem">Late</strong>}
      </span>
      <details>
        <summary aria-label={`Edit ${payment.title}`}>Edit</summary>
        <SaveForm
          className="line tasks"
          send={(form, button) =>
            button === "delete"
              ? remove(path)
              : put(path, {
                  title: typed(form, "title"),
                  amount: typed(form, "amount"),
                  due: typed(form, "due"),
                  receivedOn: typed(form, "receivedOn"),
                })
          }
        >
          <div>
            <label htmlFor={`payment-${payment.id}`}>Payment</label>
            <input id={`payment-${payment.id}`} name="title" maxLength={200} defaultValue={payment.title} required />
          </div>
          <div><Amount id={`amount-${payment.id}`} defaultValue={payment.amount} /></div>
          <div>
            <label htmlFor={`paydue-${payment.id}`}>Due</label>
            <input id={`paydue-${payment.id}`} name="due" type="date" defaultValue={payment.dueDate ?? ""} />
          </div>
          <div>
            <label htmlFor={`received-${payment.id}`}>Received on</label>
            <input id={`received-${payment.id}`} name="receivedOn" type="date" defaultValue={payment.receivedOn ?? ""} />
          </div>
          <div className="actions">
            <button>Save</button>
            <button className="quiet" value="delete" formNoValidate>Delete</button>
          </div>
        </SaveForm>
      </details>
    </li>
  );
}

function Amount({ id, defaultValue }: { id: string; defaultValue?: string }) {
  return (
    <>
      <label htmlFor={id}>Amount in dollars</label>
      <input
        id={id}
        name="amount"
        type="number"
        min="0.01"
        max="9999999"
        step="0.01"
        inputMode="decimal"
        required
        defaultValue={defaultValue}
      />
    </>
  );
}

export function Notes({ wedding }: Props) {
  const path = `${pathOf(wedding)}/notes`;
  return (
    <section id="notes">
      <h2>Private notes</h2>
      <p>Only you can see these.</p>
      {wedding.notes.map((note) => (
        <SaveForm
          key={note.id}
          className="panel note-form"
          send={(form, button) =>
            button === "delete" ? remove(`${path}/${note.id}`) : put(`${path}/${note.id}`, { body: typed(form, "body") })
          }
        >
          <textarea name="body" rows={3} aria-label="Private note" maxLength={100_000} required defaultValue={note.body} />
          <div className="actions">
            <button>Save</button>
            <details>
              <summary>Delete</summary>
              <button className="danger" value="delete" formNoValidate>Delete this note</button>
            </details>
          </div>
        </SaveForm>
      ))}
      <SaveForm className="note-form" adds send={(form) => post(path, { body: typed(form, "body") })}>
        <label htmlFor="note">New note</label>
        <textarea id="note" name="body" rows={3} maxLength={100_000} required />
        <div className="actions"><button>Add note</button></div>
      </SaveForm>
    </section>
  );
}

/** Shown until the planner lets them in or says no. The site doesn't know who it was, only that they had the code. */
export function TurnedAway({ wedding }: { wedding: Pick<PlannerWedding, "id" | "name"> }) {
  return (
    <div className="notice turned-away" role="status">
      <p><strong>Someone tried to join {wedding.name}, but the join code is used up.</strong></p>
      <p>If you let them in, tell them to type the same code again.</p>
      <div className="actions">
        <LetOneMoreIn wedding={wedding} />
        <SaveForm send={() => remove(`${pathOf(wedding)}/turned-away`)}><button className="quiet">Leave them out</button></SaveForm>
      </div>
    </div>
  );
}

function LetOneMoreIn({ wedding, second = false }: { wedding: Pick<PlannerWedding, "id">; second?: boolean }) {
  return (
    <SaveForm send={() => post(`${pathOf(wedding)}/let-one-more-in`)}>
      <button className={second ? "second" : undefined}>Let one more person in</button>
    </SaveForm>
  );
}

export function Couple({ wedding }: Props) {
  return (
    <section className="panel" id="people">
      <h2>The couple</h2>
      {wedding.people.length === 0 ? (
        <p>Nobody has joined yet.</p>
      ) : (
        <ul className="rows people">
          {wedding.people.map((member) => <MemberRow key={member.id} wedding={wedding} member={member} />)}
        </ul>
      )}
      {wedding.openSpots > 0 ? (
        <JoinCode wedding={wedding} />
      ) : (
        <>
          <p>Everyone's in, so the join code is switched off.</p>
          <LetOneMoreIn wedding={wedding} second />
        </>
      )}
    </section>
  );
}

function MemberRow({ wedding, member }: Props & { member: Member }) {
  return (
    <li>
      <div className="who"><strong>{member.name}</strong><span>{member.email}</span></div>
      <details>
        <summary aria-label={`Remove ${member.name}`}>Remove</summary>
        <p>They lose access right away, and the join code changes. A message you already sent won't work anymore.</p>
        <SaveForm send={() => remove(`${pathOf(wedding)}/people/${member.id}`)}>
          <button className="danger">Remove {member.name}</button>
        </SaveForm>
      </details>
    </li>
  );
}

function JoinCode({ wedding }: Props) {
  const message = encodeURIComponent(wedding.joinMessage);
  return (
    <>
      <h3>Join code</h3>
      <p className="code">{wedding.joinCode}</p>
      <p>
        {wedding.openSpots === 1
          ? "Works for one more person, then switches off."
          : `Works for ${wedding.openSpots} people, then switches off.`}
      </p>
      <div className="note-form">
        <label htmlFor="message">A message you can send them</label>
        <textarea id="message" rows={5} readOnly value={wedding.joinMessage} />
        <div className="actions">
          <a className="button" href={`sms:?&body=${message}`}>Text it</a>
          <a className="button second" href={`mailto:?subject=Your%20wedding%20page&body=${message}`}>Email it</a>
        </div>
      </div>
      <details>
        <summary>Replace this code</summary>
        <p>The old code stops working. Everyone who already joined stays.</p>
        <SaveForm send={() => post(`${pathOf(wedding)}/code`)}><button>Replace code</button></SaveForm>
      </details>
    </>
  );
}
