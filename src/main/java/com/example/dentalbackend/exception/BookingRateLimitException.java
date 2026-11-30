package com.example.dentalbackend.exception;

public class BookingRateLimitException extends RuntimeException {

    public BookingRateLimitException() {
        super("Too many booking requests. Please try again later.");
    }
}
