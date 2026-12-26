package dev.scriptjava;

/** When a website doesn't answer, or not with what the script wants. */
public final class WebException extends RuntimeException {
	private final int status;

	/** @param status 0 when there's no number */
	WebException(String message, int status) {
		super(message);
		this.status = status;
	}

	/** The number that websites say it with, like 404 when there's nothing at the address. 0 when it didn't answer at all. */
	public int status() {
		return status;
	}
}
