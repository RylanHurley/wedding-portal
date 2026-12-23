package com.rylanhurley.weddingportal.web;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import com.rylanhurley.weddingportal.task.Task;
import com.rylanhurley.weddingportal.wedding.NotFoundException;
import org.springframework.web.util.UriComponentsBuilder;

/** One month of to-dos and weddings, in whole weeks that start on Sunday. */
record MonthPage(YearMonth month, List<Day> days, String previous, String next) {

	record Day(LocalDate date, boolean inMonth, boolean today, List<String> weddings, List<Task> tasks) {

		/** Phones only list the days that have something. */
		public boolean isEmpty() {
			return !inMonth || weddings.isEmpty() && tasks.isEmpty();
		}
	}

	/** The month someone asked for, or this one. */
	static YearMonth pick(YearMonth asked, LocalDate today) {
		if (asked != null && Math.abs(asked.getYear() - today.getYear()) > 10) {
			throw new NotFoundException();
		}
		return asked == null ? YearMonth.from(today) : asked;
	}

	static LocalDate firstDay(YearMonth month) {
		return month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
	}

	static LocalDate lastDay(YearMonth month) {
		return month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
	}

	static MonthPage of(YearMonth month, LocalDate today, List<Task> tasks, Map<LocalDate, List<String>> weddings,
			String address) {
		Map<LocalDate, List<Task>> byDay = tasks.stream().filter(task -> task.dueDate() != null)
				.collect(Collectors.groupingBy(Task::dueDate));
		List<Day> days = firstDay(month).datesUntil(lastDay(month).plusDays(1))
				.map(date -> new Day(date, YearMonth.from(date).equals(month), date.equals(today),
						weddings.getOrDefault(date, List.of()), byDay.getOrDefault(date, List.of())))
				.toList();
		return new MonthPage(month, days, link(address, month.minusMonths(1)), link(address, month.plusMonths(1)));
	}

	private static String link(String address, YearMonth month) {
		return UriComponentsBuilder.fromUriString(address).queryParam("month", month).toUriString();
	}

	public String title() {
		return month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US));
	}

	public boolean isEmpty() {
		return days.stream().allMatch(Day::isEmpty);
	}
}
