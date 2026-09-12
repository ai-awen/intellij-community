package com.antadmin.assistant.runtime.agent;

import com.antadmin.assistant.protocol.Frames;
import com.antadmin.assistant.protocol.ProtocolConstants;
import com.antadmin.assistant.runtime.AssistantRuntime;
import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.Sink;
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry;
import com.antadmin.assistant.runtime.state.StateStore;
import com.antadmin.assistant.runtime.state.TaskSnapshot;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/**
 * Runs one assistant task per call and keeps its lifecycle. Every frame reaches the client through
 * the sink, so the HTTP layer only creates the task and then pulls the stream.
 */
public final class TaskManager {

  private final AssistantRuntime runtime;
  private final StateStore stateStore;
  private final ConfirmationRegistry confirmations;
  private final ExecutorService executor;
  private final Map<String, Future<?>> running = new ConcurrentHashMap<>();

  public TaskManager(
      AssistantRuntime runtime,
      StateStore stateStore,
      ConfirmationRegistry confirmations,
      ExecutorService executor) {
    this.runtime = Objects.requireNonNull(runtime, "runtime");
    this.stateStore = Objects.requireNonNull(stateStore, "stateStore");
    this.confirmations = Objects.requireNonNull(confirmations, "confirmations");
    this.executor = Objects.requireNonNull(executor, "executor");
  }

  /** Starts one task in the background. The caller returns the task id at once. */
  public void start(RunRequest request, Sink sink, String invocationId) {
    String taskId = request.taskId();
    stateStore.set(
        TaskSnapshot.running(taskId, request.conversationId(), request.userUid(), invocationId));
    Future<?> future =
        executor.submit(
            () -> {
              try {
                runtime.run(request, sink);
                markStatus(taskId, TaskSnapshot.Status.FINISHED);
              } catch (RuntimeException error) {
                markStatus(taskId, TaskSnapshot.Status.FAILED);
              } finally {
                running.remove(taskId);
                confirmations.clear(taskId);
              }
            });
    running.put(taskId, future);
  }

  /**
   * Cancels one running task.
   *
   * @return true when a running task accepted the cancel
   */
  public boolean cancel(String taskId, Sink sink) {
    Future<?> future = running.remove(taskId);
    confirmations.clear(taskId);
    if (future == null) {
      return false;
    }
    future.cancel(true);
    markStatus(taskId, TaskSnapshot.Status.CANCELLED);
    sink.acceptAll(
        Frames.errorAndFinish(
            ProtocolConstants.ERROR_CODE_ASSISTANT_STREAM, "任务已取消", ""));
    return true;
  }

  /**
   * Hands one tool decision to the waiting task.
   *
   * @return true when a waiting tool accepted the decision
   */
  public boolean confirmTool(String taskId, String confirmationId, boolean confirmed) {
    return confirmations.submit(taskId, confirmationId, confirmed);
  }

  public Optional<TaskSnapshot> snapshot(String taskId) {
    return stateStore.get(taskId);
  }

  public boolean isRunning(String taskId) {
    return running.containsKey(taskId);
  }

  private void markStatus(String taskId, TaskSnapshot.Status status) {
    stateStore.get(taskId).ifPresent(snapshot -> stateStore.set(snapshot.withStatus(status)));
  }
}
