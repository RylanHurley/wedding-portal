import { useState } from "react";
import { Link, useLoaderData } from "react-router";
import { post } from "../api.ts";
import { type Said, SaveForm, Says, typed } from "../SaveForm.tsx";
import type { CoupleDocumentPage } from "../types.ts";
import { longDate } from "../words.ts";
import { CouplePage, useBase } from "./CouplePage.tsx";

export function CoupleDocument() {
  const document = useLoaderData<CoupleDocumentPage>();
  const { preview, base } = useBase();
  const [said, say] = useState<Said | null>(null);
  return (
    <CouplePage title={document.title} kind="center read" previewOf={document.previewOf}>
      <p><Link to={base}>{document.weddingName}</Link></p>
      <h1>{document.title}</h1>
      <p className="note">Updated {longDate(document.updatedOn)}</p>
      {/* The new version is already on the page, so this is news and not something to fix. */}
      <Says said={said?.problem ? { notice: said.problem } : said} />
      <article className="sheet">{document.body}</article>
      {document.canAgree && (
        <section>
          {document.agreedAs && document.agreedOn ? (
            <p className="notice">{document.agreedAs} agreed for both of you on {longDate(document.agreedOn)}.</p>
          ) : (
            <SaveForm
              className="stack"
              say={say}
              problems={{ NEWER_VERSION: "Your planner just updated this. Please read the new version first." }}
              send={(form) =>
                // The version they were looking at, so nobody agrees to words they haven't seen.
                post(`/api${base}/documents/${document.id}/agree`, {
                  version: document.version,
                  name: typed(form, "name"),
                })
              }
            >
              <p>One of you can agree for both.</p>
              <label htmlFor="name">Type your full name to agree</label>
              <input id="name" name="name" maxLength={200} autoComplete="name" required disabled={preview} />
              <button disabled={preview}>I agree</button>
            </SaveForm>
          )}
        </section>
      )}
    </CouplePage>
  );
}
