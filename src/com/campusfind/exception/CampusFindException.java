package com.campusfind.exception;

/**
 * Base custom exception for all CampusFind business errors.
 *
 * Core Java concept: Custom Exception Hierarchy (`extends RuntimeException`).
 * Carrying an HTTP status code lets our server map exceptions cleanly to REST responses.
 */
public class CampusFindException extends RuntimeException {
    private final int statusCode;

    public CampusFindException(String message, int statusCode) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
