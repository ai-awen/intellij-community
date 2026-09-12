package com.antadmin.assistant.runtime.clienttool;

import java.util.Map;

/**
 * Validated, model-visible description of one client-local tool. The client supplies the metadata,
 * and the host keeps the trusted name mapping.
 *
 * @param localKey client-owned key of the tool
 * @param displayName name shown to the user
 * @param description model-visible description
 * @param inputSchema JSON schema of the arguments
 * @param outputSchema JSON schema of the result, or null
 */
public record CapabilityDescriptor(
    String localKey,
    String displayName,
    String description,
    Map<String, Object> inputSchema,
    Map<String, Object> outputSchema) {}
