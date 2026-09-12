package com.antadmin.assistant.runtime.clienttool;

import java.util.List;

/**
 * Server-owned mapping between one client instance and its registered tools.
 *
 * @param capabilitySetId identifier the client sends with every later run
 * @param clientInstanceId client instance that registered the set
 * @param expiresAt expiry of the set, in epoch milliseconds
 * @param mappings trusted name mapping of every tool
 */
public record CapabilitySet(
    String capabilitySetId,
    String clientInstanceId,
    long expiresAt,
    List<CapabilityMapping> mappings) {

  /**
   * Trusted mapping of one tool.
   *
   * @param localKey client-owned key
   * @param capabilityId server-owned identifier
   * @param name model-visible tool name
   */
  public record CapabilityMapping(String localKey, String capabilityId, String name) {}
}
