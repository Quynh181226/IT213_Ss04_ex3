package com.example.ex3.exception;

public class IncidentETLException extends RuntimeException {
    public IncidentETLException(String message) {
        super(message);
    }

    public IncidentETLException(String message, Throwable cause) {
        super(message, cause);
    }
}
