package com.antadmin.assistant.transport.redis;

import com.antadmin.assistant.transport.Envelope;
import com.antadmin.assistant.transport.StoreUnavailableException;
import com.antadmin.assistant.transport.StreamBackend;
import com.antadmin.assistant.transport.StreamRecords;
import io.lettuce.core.Limit;
import io.lettuce.core.Range;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.SetArgs;
import io.lettuce.core.StreamMessage;
import io.lettuce.core.XAddArgs;
import io.lettuce.core.XReadArgs;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Redis Stream backend of the assistant transport. One stream holds every task, and each record
 * carries its owning task id, so the pull path filters by that field.
 *
 * <p>The blocking read uses its own connection, because a blocking command holds the connection for
 * the whole block window.
 */
public final class RedisStreamBackend implements StreamBackend, AutoCloseable {

  private final StatefulRedisConnection<String, String> commandConnection;
  private final StatefulRedisConnection<String, String> blockingConnection;
  private final boolean ownsConnections;

  /** Opens two connections of the given client and owns their lifecycle. */
  public RedisStreamBackend(RedisClient client) {
    commandConnection = client.connect();
    try {
      blockingConnection = client.connect();
    }
    catch (RuntimeException | Error failure) {
      commandConnection.close();
      throw failure;
    }
    ownsConnections = true;
  }

  /** Reuses two caller-owned connections. The caller keeps the lifecycle. */
  public RedisStreamBackend(
      StatefulRedisConnection<String, String> commandConnection,
      StatefulRedisConnection<String, String> blockingConnection) {
    this(commandConnection, blockingConnection, false);
  }

  private RedisStreamBackend(
      StatefulRedisConnection<String, String> commandConnection,
      StatefulRedisConnection<String, String> blockingConnection,
      boolean ownsConnections) {
    this.commandConnection = commandConnection;
    this.blockingConnection = blockingConnection;
    this.ownsConnections = ownsConnections;
  }

  @Override
  public void push(String taskId, String payload) {
    String resolved = StreamRecords.requireTaskId(taskId);
    Map<String, String> body = new LinkedHashMap<>();
    body.put(RedisStreamKeys.FIELD_TASK_ID, resolved);
    body.put(RedisStreamKeys.FIELD_PAYLOAD, StreamRecords.ensureSegment(payload));
    XAddArgs args =
        XAddArgs.Builder.maxlen(StreamRecords.MAX_LENGTH).approximateTrimming(true);
    try {
      commands().xadd(RedisStreamKeys.STREAM_KEY, args, body);
    } catch (RedisException error) {
      throw new StoreUnavailableException("cannot append the assistant stream record", error);
    }
  }

  @Override
  public PullResult pull(String taskId, String lastId, int count, Duration block) {
    String resolvedTask = StreamRecords.requireTaskId(taskId);
    String cursor = StreamRecords.normalizeLastId(lastId);
    int resolvedCount = StreamRecords.normalizeCount(count);
    XReadArgs args = XReadArgs.Builder.count(resolvedCount);
    if (block != null && !block.isZero() && !block.isNegative()) {
      args = args.block(block);
    }
    List<StreamMessage<String, String>> messages;
    try {
      messages =
          blockingConnection
              .sync()
              .xread(args, XReadArgs.StreamOffset.from(RedisStreamKeys.STREAM_KEY, cursor));
    } catch (RedisException error) {
      throw new StoreUnavailableException("cannot read the assistant stream", error);
    }
    return mapMessages(resolvedTask, cursor, messages);
  }

  private static PullResult mapMessages(
      String taskId,
      String cursor,
      List<StreamMessage<String, String>> messages) {
    if (messages == null || messages.isEmpty()) {
      return new PullResult(List.of(), cursor);
    }
    List<Envelope> envelopes = new ArrayList<>();
    String nextId = cursor;
    for (StreamMessage<String, String> message : messages) {
      nextId = message.getId();
      Map<String, String> body = message.getBody();
      if (body == null) {
        continue;
      }
      if (!taskId.equals(body.get(RedisStreamKeys.FIELD_TASK_ID))) {
        continue;
      }
      String payload = body.get(RedisStreamKeys.FIELD_PAYLOAD);
      String trimmed = payload == null ? "" : payload.trim();
      if (trimmed.isEmpty()) {
        continue;
      }
      envelopes.add(new Envelope(message.getId(), StreamRecords.ensureSegment(trimmed)));
    }
    return new PullResult(envelopes, nextId);
  }

  @Override
  public void ack(List<String> messageIds) {
    List<String> trimmed = StreamRecords.normalizeIds(messageIds);
    if (trimmed.isEmpty()) {
      return;
    }
    try {
      commands().xdel(RedisStreamKeys.STREAM_KEY, trimmed.toArray(String[]::new));
    } catch (RedisException error) {
      throw new StoreUnavailableException("cannot acknowledge the assistant stream records", error);
    }
  }

  @Override
  public void deleteTask(String taskId) {
    String resolved = StreamRecords.requireTaskId(taskId);
    try {
      Range<String> range = Range.create("-", "+");
      while (true) {
        List<StreamMessage<String, String>> messages =
            commands()
                .xrange(
                    RedisStreamKeys.STREAM_KEY,
                    range,
                    Limit.from(RedisStreamKeys.DELETE_BATCH));
        if (messages == null || messages.isEmpty()) {
          break;
        }
        List<String> ids = new ArrayList<>();
        for (StreamMessage<String, String> message : messages) {
          Map<String, String> body = message.getBody();
          if (body != null && resolved.equals(body.get(RedisStreamKeys.FIELD_TASK_ID))) {
            ids.add(message.getId());
          }
        }
        if (!ids.isEmpty()) {
          commands().xdel(RedisStreamKeys.STREAM_KEY, ids.toArray(String[]::new));
        }
        if (messages.size() < RedisStreamKeys.DELETE_BATCH) {
          break;
        }
        String lastId = messages.get(messages.size() - 1).getId();
        range = Range.from(Range.Boundary.excluding(lastId), Range.Boundary.including("+"));
      }
      commands().del(RedisStreamKeys.leaseKey(resolved));
    } catch (RedisException error) {
      throw new StoreUnavailableException("cannot delete the assistant stream of the task", error);
    }
  }

  @Override
  public boolean acquire(String taskId, String token, Duration ttl) {
    try {
      String result =
          commands()
              .set(
                  RedisStreamKeys.leaseKey(taskId),
                  token,
                  SetArgs.Builder.nx().px(ttl.toMillis()));
      return "OK".equals(result);
    } catch (RedisException error) {
      throw new StoreUnavailableException("cannot acquire the assistant stream lease", error);
    }
  }

  @Override
  public boolean renew(String taskId, String token, Duration ttl) {
    String key = RedisStreamKeys.leaseKey(taskId);
    try {
      String current = commands().get(key);
      if (current == null || !current.equals(token)) {
        return false;
      }
      return Boolean.TRUE.equals(commands().pexpire(key, ttl.toMillis()));
    } catch (RedisException error) {
      throw new StoreUnavailableException("cannot renew the assistant stream lease", error);
    }
  }

  @Override
  public boolean release(String taskId, String token) {
    String key = RedisStreamKeys.leaseKey(taskId);
    try {
      String current = commands().get(key);
      if (current == null || !current.equals(token)) {
        return false;
      }
      commands().del(key);
      return true;
    } catch (RedisException error) {
      throw new StoreUnavailableException("cannot release the assistant stream lease", error);
    }
  }

  @Override
  public void close() {
    if (!ownsConnections) {
      return;
    }
    try {
      commandConnection.close();
    }
    finally {
      blockingConnection.close();
    }
  }

  private RedisCommands<String, String> commands() {
    return commandConnection.sync();
  }
}
