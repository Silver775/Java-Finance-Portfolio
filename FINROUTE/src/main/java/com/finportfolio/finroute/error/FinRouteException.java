package com.finportfolio.finroute.error;

/** Fatal FINROUTE error (unreadable input, invalid configuration or write failure). */
public class FinRouteException extends RuntimeException {

    public FinRouteException(String message) {
        super(message);
    }

    public FinRouteException(String message, Throwable cause) {
        super(message, cause);
    }
}
