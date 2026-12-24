import { put, remove } from "../api.ts";
import { SaveForm, typed } from "../SaveForm.tsx";
import type { PlannerTask } from "../types.ts";
import { shortDay } from "../words.ts";

export function Due({ task }: { task: PlannerTask }) {
  return (
    <span>
      {task.dueDate && shortDay(task.dueDate)} {task.late && <strong className="problem">Late</strong>}
    </span>
  );
}

export function WhoDoesIt({ id, forCouple = false }: { id: string; forCouple?: boolean }) {
  return (
    <>
      <label htmlFor={id}>Who does it</label>
      <select id={id} name="forCouple" defaultValue={String(forCouple)}>
        <option value="false">You</option>
        <option value="true">The couple</option>
      </select>
    </>
  );
}

export const typedTask = (form: FormData) => ({
  title: typed(form, "title"),
  due: typed(form, "due"),
  forCouple: typed(form, "forCouple") === "true",
});

/** One to-do on a wedding's page, with everything the planner can do to it. */
export function TaskRow({ task }: { task: PlannerTask }) {
  const path = `/api/planner/weddings/${task.weddingId}/tasks/${task.id}`;
  return (
    <li className={task.done ? "done" : undefined}>
      <SaveForm send={() => put(`${path}/done`, { done: !task.done })}>
        <button className="tick" aria-label={`${task.done ? "Mark not done" : "Mark done"}: ${task.title}`}>
          {task.done && "✓"}
        </button>
      </SaveForm>
      <strong>{task.title}</strong>
      <Due task={task} />
      <span>{task.forCouple ? "Couple" : "You"}</span>
      <details>
        <summary aria-label={`Edit ${task.title}`}>Edit</summary>
        <SaveForm
          className="line tasks"
          send={(form, button) => (button === "delete" ? remove(path) : put(path, typedTask(form)))}
        >
          <div>
            <label htmlFor={`title-${task.id}`}>To-do</label>
            <input id={`title-${task.id}`} name="title" maxLength={200} defaultValue={task.title} required />
          </div>
          <div>
            <label htmlFor={`due-${task.id}`}>Due</label>
            <input id={`due-${task.id}`} name="due" type="date" defaultValue={task.dueDate ?? ""} />
          </div>
          <div><WhoDoesIt id={`who-${task.id}`} forCouple={task.forCouple} /></div>
          <div className="actions">
            <button>Save</button>
            <button className="quiet" value="delete" formNoValidate>Delete</button>
          </div>
        </SaveForm>
      </details>
    </li>
  );
}
