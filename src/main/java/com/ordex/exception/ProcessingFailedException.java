package com.ordex.exception;

/** Falha no processamento assíncrono. Dispara retry e, esgotado, a DLQ. */
public class ProcessingFailedException extends RuntimeException {
    public ProcessingFailedException(String message) {
        super(message);
    }
}
