package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Frame header. {@code nameSpace} stays absent unless the directive needs it. */
public record Header(
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("nameSpace") String nameSpace,
    @JsonProperty("name") String name) {

  public static Header of(String name) {
    return new Header("", name);
  }

  public static Header of(String nameSpace, String name) {
    return new Header(nameSpace, name);
  }
}
