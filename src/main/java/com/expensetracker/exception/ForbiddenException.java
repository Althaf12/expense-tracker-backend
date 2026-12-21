package com.expensetracker.exception;

/**
 * The signed-in user tried to read or change data that belongs to someone else.
 */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
