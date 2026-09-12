package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Payload of the {@code render} directive. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RenderPayload(@JsonProperty("scene") String scene) implements Payload {

  @Override
  public void validate() {
    if (!ProtocolConstants.SCENE_AGENT.equals(scene)) {
      throw ProtocolException.invalidRenderScene(scene);
    }
  }
}
