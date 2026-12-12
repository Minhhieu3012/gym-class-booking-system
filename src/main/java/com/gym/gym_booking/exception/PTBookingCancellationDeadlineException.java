package com.gym.gym_booking.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class PTBookingCancellationDeadlineException extends ResponseStatusException {

    public PTBookingCancellationDeadlineException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
