package com.example.billing.exception;

public class ApiKeyLimitExceededException extends RuntimeException {
    public ApiKeyLimitExceededException(String message) {
        super(message);
    }
}
