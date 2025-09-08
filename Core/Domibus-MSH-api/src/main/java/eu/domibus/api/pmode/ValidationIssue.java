package eu.domibus.api.pmode;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;

/**
 * @author Ion Perpegel
 * @since 4.2
 * <p>
 * Class that encapsulates information about a pMode validation: code, level and message
 */
public class ValidationIssue {

    private Level level;
    private DomibusCoreErrorCode code;
    private String message;

    public ValidationIssue( ) {
        this("", Level.NOTE);
    }

    public ValidationIssue(String message) {
        this(message, Level.NOTE);
    }

    public ValidationIssue(String message, Level level) {
        this(null, message, level);
    }

    public ValidationIssue(DomibusCoreErrorCode code, String message, Level level) {
        this.code = code;
        this.message = message;
        this.level = level;
    }

    public Level getLevel() {
        return level;
    }

    public void setLevel(Level level) {
        this.level = level;
    }

    public DomibusCoreErrorCode getCode() {
        return code;
    }

    public void setCode(DomibusCoreErrorCode code) {
        this.code = code;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    @Override
    public String toString() {
        return message;
    }

    public enum Level {
        NOTE,
        WARNING,
        ERROR,
    }
}
