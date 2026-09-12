package com.antadmin.assistant.runtime

import com.antadmin.assistant.protocol.Frame
import com.antadmin.assistant.protocol.ProtocolCodec
import com.antadmin.assistant.runtime.adk.AdkAssistantRuntime
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry
import com.antadmin.assistant.runtime.spi.Authorization
import com.antadmin.assistant.runtime.tools.WorkspaceToolProvider
import com.antadmin.assistant.transport.Envelope
import com.antadmin.assistant.transport.redis.RedisStreamBackend
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.adk.models.BaseLlm
import com.google.adk.models.BaseLlmConnection
import com.google.adk.models.LlmRequest
import com.google.adk.models.LlmResponse
import com.google.genai.types.Content
import com.google.genai.types.FunctionCall
import com.google.genai.types.Part
import io.lettuce.core.RedisClient
import io.reactivex.rxjava3.core.Flowable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@Timeout(20)
@EnabledIfEnvironmentVariable(named = "ASSISTANT_TEST_REDIS_URI", matches = ".+")
internal class EmbeddedRedisRuntimeTest {
  @TempDir
  lateinit var workspace: Path

  @Test
  fun `runs a tool after confirmation and replays the same protocol records`() {
    Files.writeString(workspace.resolve("sample.txt"), "sample text")
    val client = RedisClient.create(System.getenv("ASSISTANT_TEST_REDIS_URI"))
    val taskId = "embedded-test-" + UUID.randomUUID()
    val executor = Executors.newSingleThreadExecutor()
    try {
      RedisStreamBackend(client).use { backend ->
        try {
          val confirmations = ConfirmationRegistry()
          val turns = AtomicInteger()
          val runtime = AdkAssistantRuntime(
            { object : BaseLlm("test-model") {
              override fun generateContent(request: LlmRequest, stream: Boolean): Flowable<LlmResponse> {
                assertTrue(stream)
                val part = if (turns.getAndIncrement() == 0) {
                  Part.builder().functionCall(
                    FunctionCall.builder().id("read-sample").name("files")
                      .args(mapOf<String, Any>("action" to "read", "path" to "sample.txt")).build(),
                  ).build()
                }
                else {
                  Part.fromText("Read complete")
                }
                return Flowable.just(
                  LlmResponse.builder().content(Content.builder().role("model").parts(part).build())
                    .partial(false).turnComplete(true).build(),
                )
              }

              override fun connect(request: LlmRequest): BaseLlmConnection = throw UnsupportedOperationException()
            } },
            WorkspaceToolProvider(confirmations), { "Read the sample file." }, Authorization.permitAll(),
          )
          val request = RunRequest.builder().taskId(taskId).model("test-model")
            .workingDirectory(workspace.toString()).toolAccessMode("default")
            .messages(listOf(Message.user("Read sample.txt"))).build()
          val producer = executor.submit { runtime.run(request, StreamSink(backend, taskId, taskId)) }
          var cursor = "0-0"
          var finished = false
          val records = ArrayList<Envelope>()
          val frames = ArrayList<Frame>()
          val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
          while (!finished && System.nanoTime() < deadline) {
            val result = backend.pull(taskId, cursor, 100, Duration.ofMillis(100))
            cursor = result.nextId()
            for (record in result.envelopes()) {
              records.add(record)
              val frame = ProtocolCodec.assistantFrame(ProtocolCodec.unmarshalAdkEvent(record.payload().trim()))
              frames.add(frame)
              val content = frame.content()
              if (content?.type() == "tool_approval") {
                val approval = ObjectMapper().readTree(content.ex())
                if (approval.path("status").asText() == "pending") {
                  assertTrue(confirmations.submit(taskId, approval.path("id").asText(), true))
                }
              }
              finished = finished || frame.control()?.processControl() == "Finish"
            }
          }
          assertTrue(finished)
          producer.get(5, TimeUnit.SECONDS)
          assertEquals(2, turns.get())
          assertTrue(frames.any { it.content()?.type() == "tool_result" && it.content().ex().contains("sample text") })
          assertTrue(frames.any { it.content()?.type() == "markdown" && it.content().data() == "Read complete" })
          assertEquals(records, backend.pull(taskId, "0-0", 100, Duration.ofMillis(100)).envelopes())
        }
        finally {
          backend.deleteTask(taskId)
        }
      }
    }
    finally {
      executor.shutdownNow()
      client.shutdown()
    }
  }
}
