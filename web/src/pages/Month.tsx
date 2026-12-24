import { Link } from "react-router";
import type { CalendarDay, DayTask, MonthPage } from "../types.ts";
import { month, weekday } from "../words.ts";

/** Phones only list the days that have something. */
const isEmpty = (day: CalendarDay) => !day.inMonth || day.weddings.length + day.tasks.length === 0;
const classes = (...names: (string | false)[]) => names.filter(Boolean).join(" ") || undefined;

export function Month({ page, planner }: { page: MonthPage; planner: boolean }) {
  return (
    <>
      <nav className="turn" aria-label="Month">
        <Link to={`?month=${page.previous}`} aria-label="Month before">←</Link>
        <h1>{page.title}</h1>
        <Link to={`?month=${page.next}`} aria-label="Month after">→</Link>
      </nav>
      {page.days.every(isEmpty) && <p className="empty">Nothing this month.</p>}
      <ol className="month">
        {["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"].map((name) => (
          <li key={name} className="weekday" aria-hidden="true">{name}</li>
        ))}
        {page.days.map((day) => (
          <li
            key={day.date}
            className={classes(isEmpty(day) && "none", !day.inMonth && "other", day.today && "now")}
          >
            <time dateTime={day.date}>
              <span>{weekday(day.date)}, {month(day.date)}</span> <b>{Number(day.date.slice(-2))}</b>
            </time>
            {day.weddings.map((name) => <p key={name} className="big-day">{name}</p>)}
            {day.tasks.map((task, i) => <TaskOnDay key={i} task={task} planner={planner} />)}
          </li>
        ))}
      </ol>
    </>
  );
}

function TaskOnDay({ task, planner }: { task: DayTask; planner: boolean }) {
  return (
    <p className={classes(task.done && "done", planner && task.forCouple && "theirs")}>
      {planner ? <Link to={`/planner/weddings/${task.weddingId}`}>{task.title}</Link> : task.title}
      {planner && <span>{task.weddingName}{task.forCouple && " (couple)"}</span>}
      {task.done && <span>Done</span>}
      {task.late && <strong className="problem">Late</strong>}
    </p>
  );
}
