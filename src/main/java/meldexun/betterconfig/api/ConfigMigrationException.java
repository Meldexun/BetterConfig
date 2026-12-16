package meldexun.betterconfig.api;

import meldexun.betterconfig.api.ConfigMigrationHandler.ErrorType;

/**
 * Thrown by {@link ConfigMigrationHandler.ErrorHandler#THROW} and, in a development environment, by
 * {@link ConfigMigrationHandler.ErrorHandler#DEFAULT}.
 */
public class ConfigMigrationException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final ErrorType type;

	public ConfigMigrationException(ErrorType type, String message) {
		super(type + ": " + message);
		this.type = type;
	}

	public ErrorType getType() {
		return this.type;
	}

}
