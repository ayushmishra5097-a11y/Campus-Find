package com.campusfind.exception;

/**
 * Thrown when a claim violates business rules, e.g., claiming an already returned item (HTTP 409).
 */
public class InvalidClaimException extends CampusFindException {
    public InvalidClaimException(String message) {
        super(message, 409);
    }
}
