package com.antadmin.assistant.runtime;

/** One user decision on a pending ADK tool confirmation. */
public record ToolConfirmationDecision(String confirmationId, boolean confirmed) {}
