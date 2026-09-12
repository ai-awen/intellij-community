package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.core.SerializableString;
import com.fasterxml.jackson.core.io.CharacterEscapes;
import com.fasterxml.jackson.core.io.SerializedString;

/**
 * Escapes {@code <}, {@code >} and {@code &} as {@code \\u003c}, {@code \\u003e} and {@code \\u0026}.
 * The Go {@code encoding/json} package escapes the same characters, so the wire bytes stay equal.
 * The escaping also stops a tool result string from closing a Markdown tool tag early.
 */
final class HtmlSafeEscapes extends CharacterEscapes {

  private static final long serialVersionUID = 1L;

  private final int[] escapes;

  HtmlSafeEscapes() {
    int[] table = CharacterEscapes.standardAsciiEscapesForJSON();
    table['<'] = CharacterEscapes.ESCAPE_CUSTOM;
    table['>'] = CharacterEscapes.ESCAPE_CUSTOM;
    table['&'] = CharacterEscapes.ESCAPE_CUSTOM;
    this.escapes = table;
  }

  @Override
  public int[] getEscapeCodesForAscii() {
    return escapes;
  }

  @Override
  public SerializableString getEscapeSequence(int character) {
    return switch (character) {
      case '<' -> new SerializedString("\\u003c");
      case '>' -> new SerializedString("\\u003e");
      case '&' -> new SerializedString("\\u0026");
      default -> null;
    };
  }
}
