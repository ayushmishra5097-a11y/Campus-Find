package com.campusfind.exception;

/**
 * Thrown when an item or claim ID does not exist (HTTP 404).
 */
public class ItemNotFoundException extends CampusFindException {
    public ItemNotFoundException(String message) {
        super(message, 404);
    }
}
