package com.antadmin.assistant.transport;

/** Provides both the stream records and the pull leases of one task. */
public interface StreamBackend extends StreamStore, LeaseManager {}
