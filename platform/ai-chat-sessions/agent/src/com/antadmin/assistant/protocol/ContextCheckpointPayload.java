package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

/** One immutable rolling summary of a complete message prefix. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ContextCheckpointPayload(
    @JsonProperty("checkpointId") String checkpointId,
    @JsonProperty("version") long version,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("parentCheckpointId")
        String parentCheckpointId,
    @JsonProperty("summary") String summary,
    @JsonProperty("coveredThroughMessageId") String coveredThroughMessageId,
    @JsonProperty("sourceTokenCount") long sourceTokenCount,
    @JsonProperty("compactedTokenCount") long compactedTokenCount,
    @JsonProperty("digest") String digest,
    @JsonProperty("createdAt") String createdAt)
    implements Payload {

  /** Binds one checkpoint summary to its covered message boundary. */
  public static String digest(String summary, String coveredThroughMessageId) {
    String source = (summary == null ? "" : summary) + '\0'
        + (coveredThroughMessageId == null ? "" : coveredThroughMessageId);
    try {
      byte[] hash = MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8));
      StringBuilder builder = new StringBuilder(hash.length * 2);
      for (byte value : hash) {
        builder.append(Character.forDigit((value >> 4) & 0xF, 16));
        builder.append(Character.forDigit(value & 0xF, 16));
      }
      return builder.toString();
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException("SHA-256 is not available", error);
    }
  }

  @Override
  public void validate() {
    String expected = digest(summary, coveredThroughMessageId);
    boolean createdAtValid = true;
    try {
      OffsetDateTime.parse(createdAt == null ? "" : createdAt);
    } catch (DateTimeParseException error) {
      createdAtValid = false;
    }
    boolean parentPresent = parentCheckpointId != null && !parentCheckpointId.isBlank();
    if (isBlank(checkpointId)
        || version <= 0
        || (version == 1 && parentPresent)
        || (version > 1 && !parentPresent)
        || isBlank(summary)
        || isBlank(coveredThroughMessageId)
        || sourceTokenCount <= 0
        || compactedTokenCount <= 0
        || compactedTokenCount >= sourceTokenCount
        || digest == null
        || !expected.equalsIgnoreCase(digest.trim())
        || !createdAtValid) {
      throw ProtocolException.invalidContextCheckpoint();
    }
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
