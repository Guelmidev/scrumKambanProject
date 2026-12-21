package com.agileorganizer.exception;

import org.springframework.http.HttpStatus;

import java.util.Collections;
import java.util.Map;

public class BusinessException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String actionHint;
    private final Map<String, Object> details;

    public BusinessException(HttpStatus status, String code, String message, String actionHint, Map<String, Object> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.actionHint = actionHint;
        this.details = details != null ? details : Collections.emptyMap();
    }

    public BusinessException(HttpStatus status, String code, String message, String actionHint) {
        this(status, code, message, actionHint, Collections.emptyMap());
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getActionHint() {
        return actionHint;
    }

    public Map<String, Object> getDetails() {
        return details;
    }
}
