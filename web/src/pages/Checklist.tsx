import { Link, useLoaderData } from "react-router";
import { post, put, remove } from "../api.ts";
import { SaveForm, typed } from "../SaveForm.tsx";
import type { ChecklistItem } from "../types.ts";
import { UNITS, when } from "../words.ts";
import { PlannerPage } from "./PlannerPage.tsx";
import { WhoDoesIt } from "./TaskRow.tsx";

const typedStep = (form: FormData) => ({
  title: typed(form, "title"),
  amount: typed(form, "amount") ? Number(typed(form, "amount")) : null,
  unit: typed(form, "unit"),
  forCouple: typed(form, "forCouple") === "true",
});

export function Checklist() {
  const items = useLoaderData<ChecklistItem[]>();
  return (
    <PlannerPage title="Your checklist">
      <p className="narrow"><Link to="/planner">All weddings</Link></p>
      <h1>Your checklist</h1>
      <p>Every new wedding starts with these steps, dated from the wedding day. Changes here don't touch weddings you already have.</p>
      <ul className="rows docs">
        {items.map((item) => <Step key={JSON.stringify(item)} item={item} />)}
      </ul>
      <SaveForm className="panel line steps" adds send={(form) => post("/api/planner/checklist", typedStep(form))}>
        <div><label htmlFor="title">New step</label><input id="title" name="title" maxLength={200} required /></div>
        <div><label htmlFor="amount">Before the wedding</label><HowLong id="amount" /></div>
        <div><WhoDoesIt id="who" /></div>
        <button>Add</button>
      </SaveForm>
    </PlannerPage>
  );
}

function Step({ item }: { item: ChecklistItem }) {
  const path = `/api/planner/checklist/${item.id}`;
  return (
    <li>
      <strong>{item.title}</strong>
      <span>{when(item)}, {item.forCouple ? "the couple" : "you"}</span>
      <details>
        <summary aria-label={`Edit ${item.title}`}>Edit</summary>
        <SaveForm
          className="note-form"
          send={(form, button) => (button === "delete" ? remove(path) : put(path, typedStep(form)))}
        >
          <div>
            <label htmlFor={`title-${item.id}`}>Step</label>
            <input id={`title-${item.id}`} name="title" maxLength={200} defaultValue={item.title} required />
          </div>
          <div>
            <label htmlFor={`amount-${item.id}`}>How long before the wedding (empty for any time)</label>
            <HowLong id={`amount-${item.id}`} item={item} />
          </div>
          <div><WhoDoesIt id={`who-${item.id}`} forCouple={item.forCouple} /></div>
          <div className="actions">
            <button>Save</button>
            <button className="quiet" value="delete" formNoValidate>Delete</button>
          </div>
        </SaveForm>
      </details>
    </li>
  );
}

function HowLong({ id, item }: { id: string; item?: ChecklistItem }) {
  return (
    <div className="share">
      <input id={id} name="amount" type="number" min="1" max="999" inputMode="numeric" defaultValue={item?.amount ?? ""} />
      <select name="unit" aria-label="Days, weeks or months" defaultValue={item?.unit ?? "MONTHS"}>
        {Object.entries(UNITS).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </select>
    </div>
  );
}
