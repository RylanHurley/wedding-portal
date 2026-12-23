package com.rylanhurley.weddingportal.task;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.wedding.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** To-dos. Every change names the wedding too, so an id from another wedding finds nothing. */
@Service
public class TaskService {

	private static final String SELECT = """
			select t.id, t.wedding_id, w.name as wedding_name, t.title, t.due_date, t.for_couple,
				t.done_at is not null as done, t.from_checklist
			from task t join wedding w on w.id = t.wedding_id
			""";
	private static final String ORDER = " order by t.done_at is not null, t.due_date nulls last, t.title";

	private final JdbcClient jdbc;

	TaskService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Everything not done yet, across all weddings. */
	public List<Task> open() {
		return jdbc.sql(SELECT + "where t.done_at is null" + ORDER).query(Task.class).list();
	}

	public List<Task> of(UUID weddingId) {
		return jdbc.sql(SELECT + "where t.wedding_id = :wedding" + ORDER).param("wedding", weddingId)
				.query(Task.class).list();
	}

	public List<Task> forCouple(UUID weddingId) {
		return of(weddingId).stream().filter(Task::forCouple).toList();
	}

	/** Done ones too, so a calendar shows what was finished. */
	public List<Task> between(LocalDate first, LocalDate last) {
		return jdbc.sql(SELECT + "where t.due_date between :first and :last" + ORDER)
				.param("first", first).param("last", last).query(Task.class).list();
	}

	public void add(UUID weddingId, String title, LocalDate dueDate, boolean forCouple) {
		jdbc.sql("""
				insert into task (id, wedding_id, title, due_date, for_couple)
				values (:id, :wedding, :title, :due, :forCouple)
				""")
				.param("id", UUID.randomUUID()).param("wedding", weddingId).param("title", title.trim())
				.param("due", dueDate).param("forCouple", forCouple).update();
	}

	/** Once she picks a different date herself, it no longer moves with the wedding. */
	public void change(UUID weddingId, UUID taskId, String title, LocalDate dueDate, boolean forCouple) {
		mustChangeOne(jdbc.sql("""
				update task set title = :title, for_couple = :forCouple, due_date = cast(:due as date),
					before_amount = case when due_date is not distinct from cast(:due as date) then before_amount end,
					before_unit = case when due_date is not distinct from cast(:due as date) then before_unit end
				where id = :id and wedding_id = :wedding
				""")
				.param("title", title.trim()).param("forCouple", forCouple).param("due", dueDate)
				.param("id", taskId).param("wedding", weddingId).update());
	}

	public void setDone(UUID weddingId, UUID taskId, boolean done) {
		mustChangeOne(jdbc.sql("""
				update task set done_at = case when :done then coalesce(done_at, now()) end
				where id = :id and wedding_id = :wedding
				""").param("done", done).param("id", taskId).param("wedding", weddingId).update());
	}

	/** The couple can only touch to-dos that are theirs. */
	public void setDoneByCouple(UUID weddingId, UUID taskId, boolean done) {
		if (forCouple(weddingId).stream().noneMatch(task -> task.id().equals(taskId))) {
			throw new NotFoundException();
		}
		setDone(weddingId, taskId, done);
	}

	public void delete(UUID weddingId, UUID taskId) {
		mustChangeOne(jdbc.sql("delete from task where id = :id and wedding_id = :wedding")
				.param("id", taskId).param("wedding", weddingId).update());
	}

	private static void mustChangeOne(int rows) {
		if (rows != 1) {
			throw new NotFoundException();
		}
	}
}
