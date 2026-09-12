package com.antadmin.assistant.runtime.clienttool;

/**
 * Result of one client-side tool execution.
 *
 * @param executionId execution the server authorized
 * @param status one of the tool execution statuses of the protocol
 * @param result structured result, or null on a failure
 * @param error error text, or an empty string
 */
public record ClientToolExecutionResult(
    String executionId, String status, Object result, String error) {}
