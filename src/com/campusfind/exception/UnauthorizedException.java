package com.campusfind.exception;

/**
 * Thrown when a passkey does not match the item reporter or Campus Admin (HTTP 403).
 */
public class UnauthorizedException extends CampusFindException {
    public UnauthorizedException(String message) {
        super(message, 403);
    }
}
