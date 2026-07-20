package com.fraudengine.exception;

public class TransactionAlreadyProcessedException extends RuntimeException {
    public TransactionAlreadyProcessedException(String transactionId) {
        super("Transaction already evaluated: " + transactionId);
    }
}
