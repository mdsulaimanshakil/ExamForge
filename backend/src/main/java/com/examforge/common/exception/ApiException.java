package com.examforge.common.exception;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * Base class for every expected business/API error. Features never edit the global handler; they
 * throw a subclass (or this class) with a stable string {@code code} from their own
 * {@code XxxErrorCodes} constants.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final List<FieldViolation> violations;
    private final Map<String, Object> properties;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, List.of(), Map.of());
    }

    public ApiException(HttpStatus status, String code, String message, List<FieldViolation> violations) {
        this(status, code, message, violations, Map.of());
    }

    public ApiException(HttpStatus status, String code, String message, Map<String, Object> properties) {
        this(status, code, message, List.of(), properties);
    }

    public ApiException(
            HttpStatus status,
            String code,
            String message,
            List<FieldViolation> violations,
            Map<String, Object> properties) {
        super(message);
        this.status = status;
        this.code = code;
        this.violations = violations == null ? List.of() : List.copyOf(violations);
        this.properties = properties == null ? Map.of() : Map.copyOf(properties);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public List<FieldViolation> getViolations() {
        return violations;
    }

    public Map<String, Object> getProperties() {
        return properties;
    }
}
