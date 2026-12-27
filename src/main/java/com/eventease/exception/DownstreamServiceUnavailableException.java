package com.eventease.exception;

public class DownstreamServiceUnavailableException extends RuntimeException {

    public DownstreamServiceUnavailableException(String serviceName) {
        super(serviceName + " is temporarily unavailable");
    }
}
