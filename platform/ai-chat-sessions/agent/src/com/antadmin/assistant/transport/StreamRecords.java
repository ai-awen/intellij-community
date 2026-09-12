package com.antadmin.assistant.transport;

import java.util.ArrayList;
import java.util.List;

/** Shared stream record rules of every backend. */
public final class StreamRecords {

  /** Upper bound of the retained records. It mirrors the Go {@code assistantStreamMaxLength}. */
  public static final int MAX_LENGTH = 20000;

  /** Record separator of the NDJSON payload. */
  public static final String SEGMENT = "\n";

  /** Cursor that reads a stream from its first record. */
  public static final String INITIAL_LAST_ID = "0-0";

  /** Cursor that reads only the records after the current tail. */
  public static final String TAIL_LAST_ID = "$";

  public static final int DEFAULT_COUNT = 100;

  private StreamRecords() {}

  /** Appends the record separator when the payload does not end with it. */
  public static String ensureSegment(String payload) {
    String value = payload == null ? "" : payload;
    return value.endsWith(SEGMENT) ? value : value + SEGMENT;
  }

  public static String normalizeLastId(String lastId) {
    String value = lastId == null ? "" : lastId.trim();
    return value.isEmpty() ? INITIAL_LAST_ID : value;
  }

  public static int normalizeCount(int count) {
    return count <= 0 ? DEFAULT_COUNT : count;
  }

  public static List<String> normalizeIds(List<String> ids) {
    List<String> trimmed = new ArrayList<>();
    if (ids == null) {
      return trimmed;
    }
    for (String id : ids) {
      String value = id == null ? "" : id.trim();
      if (!value.isEmpty()) {
        trimmed.add(value);
      }
    }
    return trimmed;
  }

  /** Returns the millisecond part of one stream id. It orders the memory backend records. */
  public static long idNumber(String id) {
    String value = id == null ? "" : id.trim();
    if (value.isEmpty() || TAIL_LAST_ID.equals(value)) {
      return 0;
    }
    int dash = value.indexOf('-');
    String head = dash < 0 ? value : value.substring(0, dash);
    try {
      return Long.parseLong(head);
    } catch (NumberFormatException error) {
      return 0;
    }
  }

  public static String requireTaskId(String taskId) {
    String value = taskId == null ? "" : taskId.trim();
    if (value.isEmpty()) {
      throw new IllegalArgumentException("taskId 不能为空");
    }
    return value;
  }
}
