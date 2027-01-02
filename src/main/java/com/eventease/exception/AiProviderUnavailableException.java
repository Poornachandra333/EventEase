package com.eventease.exception;

public class AiProviderUnavailableException extends RuntimeException {

    public AiProviderUnavailableException(Throwable cause) {
        super("AI provider is temporarily unavailable", cause);
    }
}
