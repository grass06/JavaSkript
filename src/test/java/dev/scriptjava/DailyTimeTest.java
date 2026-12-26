package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class DailyTimeTest extends RunningScriptTest {
	private static final int DAY = 24 * 60 * 60 * 20;

	@AfterEach
	void forget() {
		Script.vars.delete("everyday");
	}

	/** The time that it is after this many ticks. */
	private String inTicks(int ticks) {
		return Instant.ofEpochMilli(platform.currentMillis() + ticks * 50L).atZone(ZoneId.systemDefault())
				.format(DateTimeFormatter.ofPattern("H:mm:ss"));
	}

	@Test
	void itRunsOnceADay() throws Throwable {
		String time = inTicks(100);
		start(script -> script.everyDay(time, () -> heard.add("x")));
		platform.tick(99);
		assertEquals(List.of(), heard);
		platform.tick(22);
		assertEquals(List.of("x"), heard);
		platform.tick(DAY - 60);
		assertEquals(1, heard.size());
		platform.tick(60);
		assertEquals(2, heard.size());
		runtime.close();
		platform.tick(DAY);
		assertEquals(2, heard.size());
	}

	@Test
	void afterAReloadItGoesOn() throws Throwable {
		String time = inTicks(100);
		start(script -> script.everyDay(time, () -> heard.add("first")));
		platform.tick(150);
		runtime.close();
		ScriptRuntime second = runtime(null);
		start(second, script -> script.everyDay(time, () -> heard.add("second")));
		platform.tick(100);
		assertEquals(List.of("first"), heard);
		second.close();
	}

	@Test
	void whatWasMissedRunsAsSoonAsItsBack() throws Throwable {
		String time = inTicks(100);
		start(script -> script.everyDay(time, () -> heard.add("first")));
		runtime.close();
		platform.tick(3 * DAY);
		ScriptRuntime second = runtime(null);
		start(second, script -> script.everyDay(time, () -> heard.add("second")));
		platform.tick(100);
		assertEquals(List.of("second"), heard);
		second.close();
	}

	@Test
	void aNewOneDoesntRunForTheTimeBeforeIt() throws Throwable {
		String time = inTicks(-100);
		start(script -> script.everyDay(time, () -> heard.add("x")));
		platform.tick(200);
		assertEquals(List.of(), heard);
		runtime.close();
	}

	private static long millis(LocalDateTime time) {
		return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
	}

	@Test
	void theNextTime() {
		LocalDate day = LocalDate.of(2026, 1, 10);
		DailyTime evening = DailyTime.of("20:00");
		assertEquals(millis(day.atTime(20, 0)), evening.firstAfter(millis(day.atTime(8, 0))));
		assertEquals(millis(day.plusDays(1).atTime(20, 0)), evening.firstAfter(millis(day.atTime(20, 0))));
		assertEquals(millis(day.plusDays(1).atTime(0, 0)), DailyTime.of("0:00").firstAfter(millis(day.atTime(23, 59))));
		assertEquals("08:30", DailyTime.of(" 8:30 ").toString());
		assertEquals("08:30:15", DailyTime.of("08:30:15").toString());
		assertEquals("00:00", DailyTime.of("24:00").toString());
	}

	@Test
	void mistakesAreExplained() {
		for (String wrong : List.of("", "25:00", "8", "20.00", "8pm")) {
			assertEquals("'" + wrong + "' isn't a time of the day. Write it like \"20:00\".",
					assertThrows(IllegalArgumentException.class, () -> DailyTime.of(wrong)).getMessage());
		}
	}
}
