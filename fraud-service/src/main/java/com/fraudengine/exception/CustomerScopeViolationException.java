package com.fraudengine.exception;

public class CustomerScopeViolationException extends RuntimeException {

    public CustomerScopeViolationException(String detail) {
        super("Access denied: '" + detail + "' is outside your permitted customer scope");
    }
}
