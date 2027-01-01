package com.agentflow.execution.application;

/** Marker exception for transient failures that a step executor considers safe to retry. */
public class RetryableStepException extends RuntimeException {
    public RetryableStepException(String message) { super(message); }
    public RetryableStepException(String message, Throwable cause) { super(message, cause); }
}
