package com.rylanhurley.weddingportal.web;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

import com.rylanhurley.weddingportal.wedding.Wedding;

/** The card at the top of a wedding's page, worded like a printed invitation. */
record Invitation(String first, String second, String day, String year, String place, Long daysToGo) {

	private static final String[] ONES = { "", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
			"ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen",
			"nineteen" };
	private static final String[] TENS = { "", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty",
			"ninety" };
	private static final String[] DAYS = { "", "first", "second", "third", "fourth", "fifth", "sixth", "seventh",
			"eighth", "ninth", "tenth", "eleventh", "twelfth", "thirteenth", "fourteenth", "fifteenth", "sixteenth",
			"seventeenth", "eighteenth", "nineteenth", "twentieth", "twenty-first", "twenty-second", "twenty-third",
			"twenty-fourth", "twenty-fifth", "twenty-sixth", "twenty-seventh", "twenty-eighth", "twenty-ninth",
			"thirtieth", "thirty-first" };

	static Invitation of(Wedding wedding, LocalDate today) {
		return of(wedding.getName(), wedding.getWeddingDate(), wedding.getPlace(), today);
	}

	static Invitation of(String name, LocalDate date, String place, LocalDate today) {
		String[] names = name.split("\\s+(?:&|and)\\s+", 2);
		String second = names.length == 2 ? names[1] : null;
		if (date == null) {
			return new Invitation(names[0], second, null, null, place, null);
		}
		String day = "%s, the %s of %s".formatted(date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.US),
				DAYS[date.getDayOfMonth()], date.getMonth().getDisplayName(TextStyle.FULL, Locale.US));
		long days = ChronoUnit.DAYS.between(today, date);
		return new Invitation(names[0], second, day, year(date.getYear()), place, days < 0 ? null : days);
	}

	private static String year(int year) {
		int rest = year - 2000;
		if (rest < 0 || rest > 99) {
			return String.valueOf(year);
		}
		String words = rest < 20 ? ONES[rest] : TENS[rest / 10] + (rest % 10 == 0 ? "" : "-" + ONES[rest % 10]);
		return ("two thousand " + words).trim();
	}
}
