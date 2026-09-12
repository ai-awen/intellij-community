package com.antadmin.assistant.transport;

/**
 * One replayable stream record. {@code lastId} is the transport cursor, not the ADK event id.
 *
 * @param lastId transport message id of the record
 * @param payload one or more application protocol JSON lines
 */
public record Envelope(String lastId, String payload) {}
