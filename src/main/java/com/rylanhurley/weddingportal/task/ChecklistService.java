package com.rylanhurley.weddingportal.task;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.task.ChecklistItem.Unit;
import com.rylanhurley.weddingportal.wedding.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The planner's standard steps, and giving each wedding its own dated copy. */
@Service
@Transactional
public class ChecklistService {

	private final JdbcClient jdbc;
	private final PortalProperties portal;

	ChecklistService(JdbcClient jdbc, PortalProperties portal) {
		this.jdbc = jdbc;
		this.portal = portal;
	}

	/** Earliest step first. */
	public List<ChecklistItem> items() {
		return jdbc.sql("""
				select id, title, amount, unit, for_couple from checklist_item
				order by amount * case unit when 'MONTHS' then 30.4 when 'WEEKS' then 7 else 1 end desc nulls last, title
				""").query(ChecklistItem.class).list();
	}

	public void add(String title, Integer amount, Unit unit, boolean forCouple) {
		jdbc.sql("""
				insert into checklist_item (id, title, amount, unit, for_couple)
				values (:id, :title, :amount, :unit, :forCouple)
				""")
				.param("id", UUID.randomUUID()).param("title", title.trim()).param("amount", amount)
				.param("unit", amount == null ? null : unit.name()).param("forCouple", forCouple).update();
	}

	public void change(UUID itemId, String title, Integer amount, Unit unit, boolean forCouple) {
		mustChangeOne(jdbc.sql("""
				update checklist_item set title = :title, amount = :amount, unit = :unit, for_couple = :forCouple
				where id = :id
				""")
				.param("title", title.trim()).param("amount", amount).param("unit", amount == null ? null : unit.name())
				.param("forCouple", forCouple).param("id", itemId).update());
	}

	public void delete(UUID itemId) {
		mustChangeOne(jdbc.sql("delete from checklist_item where id = :id").param("id", itemId).update());
	}

	/**
	 * Gives a new wedding its own copy. A step whose time has already passed gets no date, so a wedding booked at
	 * short notice doesn't start out late.
	 */
	public void start(UUID weddingId, LocalDate wedding) {
		for (ChecklistItem item : items()) {
			jdbc.sql("""
					insert into task (id, wedding_id, title, due_date, for_couple, from_checklist, before_amount, before_unit)
					values (:id, :wedding, :title, :due, :forCouple, true, :amount, :unit)
					""")
					.param("id", UUID.randomUUID()).param("wedding", weddingId).param("title", item.title())
					.param("due", due(wedding, item.amount(), item.unit(), null)).param("forCouple", item.forCouple())
					.param("amount", item.amount()).param("unit", item.unit() == null ? null : item.unit().name())
					.update();
		}
	}

	/** Moves the open steps along with the wedding. A date the planner picked herself stays where she put it. */
	public void move(UUID weddingId, LocalDate wedding) {
		record Step(UUID id, LocalDate dueDate, Integer beforeAmount, Unit beforeUnit) {
		}
		List<Step> steps = jdbc.sql("""
				select id, due_date, before_amount, before_unit from task
				where wedding_id = :wedding and before_amount is not null and done_at is null
				""").param("wedding", weddingId).query(Step.class).list();
		for (Step step : steps) {
			jdbc.sql("update task set due_date = :due where id = :id")
					.param("due", due(wedding, step.beforeAmount(), step.beforeUnit(), step.dueDate()))
					.param("id", step.id()).update();
		}
	}

	/** Something that had a date and was late stays late. */
	private LocalDate due(LocalDate wedding, Integer amount, Unit unit, LocalDate current) {
		if (wedding == null || amount == null) {
			return null;
		}
		LocalDate due = unit.before(wedding, amount);
		return due.isBefore(portal.today()) && current == null ? null : due;
	}

	private static void mustChangeOne(int rows) {
		if (rows != 1) {
			throw new NotFoundException();
		}
	}
}
