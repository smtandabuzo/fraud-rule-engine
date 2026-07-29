package com.fraudengine.exception;

public class FraudEngineException extends RuntimeException {
    public FraudEngineException(String message) {
        super(message);
    }

    public FraudEngineException(String message, Throwable cause) {
        super(message, cause);
    }
}
