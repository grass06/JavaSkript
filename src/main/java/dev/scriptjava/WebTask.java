package dev.scriptjava;

/** Something that a script gets from a website. */
public final class WebTask implements Task {
	/** Where the script asked for it, for errors that only show later. */
	final StackTraceElement[] place = new Throwable().getStackTrace();
	/** Null when the console should say what's wrong. */
	volatile ThingCallback<? super WebException> onError;
	Task task;

	WebTask() {}

	/** Runs code when it doesn't work. Without this, the console says what's wrong: {@code error -> send(player, "<red>Try later")}. */
	public WebTask onError(ThingCallback<? super WebException> code) {
		onError = code;
		return this;
	}

	@Override
	public void cancel() {
		task.cancel();
	}

	@Override
	public boolean isCancelled() {
		return task.isCancelled();
	}
}
