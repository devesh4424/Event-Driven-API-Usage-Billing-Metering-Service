package com.example.billing.exception;

public class DuplicatePlanException extends RuntimeException {
    public DuplicatePlanException(String message) {
        super(message);
    }
}
