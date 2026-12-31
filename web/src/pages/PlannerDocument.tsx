import { useState } from "react";
import { Link, useLoaderData, useNavigate } from "react-router";
import { get, post, put, remove } from "../api.ts";
import { type Said, SaveForm, Says, typed } from "../SaveForm.tsx";
import type { PlannerDocument as Document } from "../types.ts";
import { AUDIENCES, shortDate, shortDay } from "../words.ts";
import { AudienceSelect } from "./AudienceSelect.tsx";
import { PlannerPage } from "./PlannerPage.tsx";

export function PlannerDocument() {
  const document = useLoaderData<Document>();
  const navigate = useNavigate();
  const wedding = `/planner/weddings/${document.weddingId}`;
  const path = `/api${wedding}/documents/${document.id}`;
  const [said, say] = useState<Said | null>(null);
  // Kept here and not read back after saving, so typing on while it saves is safe.
  const [text, setText] = useState(document.editorText);

  async function save(_: FormData, button: string) {
    if (button === "publish") {
      await post(`${path}/publish`, { text });
      return "Published.";
    }
    if (button === "discard") {
      await remove(`${path}/draft`);
      setText((await get<Document>(path)).editorText);
      return "Draft thrown away. This is the published version.";
    }
    await put(`${path}/draft`, { text });
    return "Draft saved. Only you can see it.";
  }

  return (
    <PlannerPage title={document.title}>
      <p><Link to={wedding}>{document.weddingName}</Link></p>
      <h1>{document.title}</h1>
      <Says said={said} />
      {document.version === null || document.publishedOn === null ? (
        <p>Not published yet. Only you can see this.</p>
      ) : (
        <p>
          <span>
            Version {document.version}, published {shortDay(document.publishedOn)}. Seen by: {AUDIENCES[document.audience]}.
          </span>{" "}
          {document.hasDraft && <strong className="flag">You have changes that aren't published.</strong>}
        </p>
      )}

      <SaveForm className="note-form" say={say} send={save}>
        <textarea
          rows={18}
          maxLength={100_000}
          required
          aria-label={document.title}
          value={text}
          onChange={(event) => setText(event.target.value)}
        />
        <div className="actions">
          <button className="second" value="draft" formNoValidate>Save as draft</button>
          <button value="publish">Publish</button>
          {document.version !== null && document.hasDraft && (
            <button className="quiet" value="discard" formNoValidate>Throw away draft</button>
          )}
        </div>
      </SaveForm>

      {(document.needsAgreement || document.agreements.length > 0) && (
        <section className="panel">
          <h2>Who agreed</h2>
          {document.agreements.length === 0 && <p>Nobody yet.</p>}
          <ul className="rows docs">
            {document.agreements.map((agreement) => (
              <li key={`${agreement.personId} ${agreement.number}`}>
                <strong>{agreement.typedName}</strong>
                <span>{agreement.email}</span>
                <span>Version {agreement.number}, {shortDate(agreement.agreedOn)}</span>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="panel">
        <h2>Settings</h2>
        <SaveForm
          className="note-form"
          key={JSON.stringify([document.title, document.audience, document.needsAgreement])}
          say={say}
          send={async (form) => {
            await put(path, {
              title: typed(form, "title"),
              audience: typed(form, "audience"),
              needsAgreement: form.has("needsAgreement"),
            });
            return "Settings saved.";
          }}
        >
          <label htmlFor="title">Title</label>
          <input id="title" name="title" maxLength={200} required defaultValue={document.title} />
          <label htmlFor="audience">Who can see it once it's published</label>
          <AudienceSelect id="audience" defaultValue={document.audience} />
          <label className="check">
            <input type="checkbox" name="needsAgreement" defaultChecked={document.needsAgreement} /> Ask the couple to agree to it
          </label>
          <p>One of them can agree for both. Settings change right away. If you publish a new version, the couple is asked to agree again.</p>
          <div className="actions"><button>Save settings</button></div>
        </SaveForm>
        <details>
          <summary>Delete this document</summary>
          <p>It's gone for good, for you and for them.</p>
          <SaveForm
            say={say}
            problems={{
              AGREED: "Someone agreed to this, so it can't be deleted. To hide it, set who can see it to \"Only me\".",
            }}
            send={async () => {
              await remove(path);
              await navigate(wedding);
            }}
          >
            <button className="danger">Delete document</button>
          </SaveForm>
        </details>
      </section>
    </PlannerPage>
  );
}
