package dev.scriptjava;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** A time of the day, by the clock of the server's computer. */
record DailyTime(LocalTime time) {
	private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("H:mm[:ss]");

	/** @param text like "20:00" */
	static DailyTime of(String text) {
		try {
			return new DailyTime(LocalTime.parse(text.strip(), FORMAT));
		} catch (DateTimeException e) {
			throw new IllegalArgumentException("'" + text + "' isn't a time of the day. Write it like \"20:00\".");
		}
	}

	/** The first time it's this late after a moment, both in milliseconds. */
	long firstAfter(long millis) {
		ZonedDateTime moment = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
		ZonedDateTime sameDay = moment.with(time);
		ZonedDateTime next = sameDay.isAfter(moment) ? sameDay : moment.toLocalDate().plusDays(1).atTime(time).atZone(moment.getZone());
		return next.toInstant().toEpochMilli();
	}

	@Override
	public String toString() {
		return time.toString();
	}
}
