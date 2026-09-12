package com.antadmin.assistant.runtime;

import java.util.Map;

/**
 * One structured fragment of a user message, in the original input order.
 *
 * @param type fragment type, such as text, image, file or document
 * @param value text, resource address or filter input value
 * @param data structured extension data of the editor parser
 */
public record MessagePart(String type, String value, Map<String, Object> data) {

  public static final String TYPE_TEXT = "text";

  public static MessagePart text(String value) {
    return new MessagePart(TYPE_TEXT, value, Map.of());
  }
}
