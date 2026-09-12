package com.antadmin.assistant.runtime.adk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry;
import com.antadmin.assistant.runtime.tools.WorkspaceToolProvider;
import com.google.adk.models.LlmRequest;
import com.google.adk.models.LlmResponse;
import com.google.adk.tools.FunctionTool;
import com.google.genai.types.Content;
import com.google.genai.types.FinishReason;
import com.google.genai.types.FunctionCall;
import com.google.genai.types.FunctionDeclaration;
import com.google.genai.types.FunctionResponse;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.Part;
import com.google.genai.types.Schema;
import com.google.genai.types.Tool;
import com.google.genai.types.Type;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OpenAiChatCompletionsCodecTest {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  @Test
  void requestCarriesTheSystemInstructionTheUserTextAndTheTools() {
    LlmRequest request =
        LlmRequest.builder()
            .model("deepseek-v4-flash-0731")
            .contents(List.of(content("user", Part.fromText("你好"))))
            .config(
                GenerateContentConfig.builder()
                    .systemInstruction(Content.builder().parts(Part.fromText("Be brief")).build())
                    .temperature(0.2f)
                    .maxOutputTokens(512)
                    .tools(
                        Tool.builder()
                            .functionDeclarations(
                                FunctionDeclaration.builder()
                                    .name("files")
                                    .description("Reads and writes files")
                                    .parameters(
                                        Schema.builder()
                                            .type(Type.Known.OBJECT)
                                            .properties(
                                                Map.of(
                                                    "path",
                                                    Schema.builder()
                                                        .type(Type.Known.STRING)
                                                        .build()))
                                            .required("path")
                                            .build())
                                    .build())
                            .build())
                    .build())
            .build();

    Map<String, Object> body = OpenAiChatCompletionsCodec.requestMap(request, true);

    assertEquals("deepseek-v4-flash-0731", body.get("model"));
    assertEquals(true, body.get("stream"));
    assertEquals(0.2, (double) body.get("temperature"), 0.0001);
    assertEquals(512, body.get("max_tokens"));
    List<Map<String, Object>> messages = messages(body);
    assertEquals("system", messages.get(0).get("role"));
    assertEquals("Be brief", messages.get(0).get("content"));
    assertEquals("user", messages.get(1).get("role"));
    assertEquals("你好", messages.get(1).get("content"));
    List<Map<String, Object>> tools = listOfMaps(body.get("tools"));
    assertEquals("files", map(tools.get(0).get("function")).get("name"));
    Map<String, Object> parameters = map(map(tools.get(0).get("function")).get("parameters"));
    assertEquals("object", parameters.get("type"));
    assertEquals("string", map(map(parameters.get("properties")).get("path")).get("type"));
    assertTrue(map(parameters.get("properties")).containsKey("path"));
    assertEquals(List.of("path"), parameters.get("required"));
  }

  @Test
  void requestNormalizesNestedSchemaTypesWithoutChangingLiteralValues() throws Exception {
    var choice = Schema.builder().anyOf(
        Schema.builder().type(Type.Known.STRING).enum_("STRING", "OBJECT").build(),
        Schema.builder().type(Type.Known.INTEGER).build()).build();
    var schema = Schema.builder().type(Type.Known.OBJECT)
        .properties(Map.of("type", Schema.builder().type(Type.Known.ARRAY)
            .items(Schema.builder().type(Type.Known.OBJECT).properties(Map.of("choice", choice)).build())
            .build()))
        .default_(Map.of("type", "STRING")).description("An OBJECT with a type property").build();
    var declaration = FunctionDeclaration.builder().name("nested").parameters(schema).build();
    var request = LlmRequest.builder().model("test-model")
        .config(GenerateContentConfig.builder().tools(Tool.builder().functionDeclarations(declaration).build()).build()).build();

    var body = MAPPER.readTree(OpenAiChatCompletionsCodec.requestBody(request, true));
    var parameters = body.at("/tools/0/function/parameters");
    assertEquals("object", parameters.path("type").asText());
    assertEquals("array", parameters.at("/properties/type/type").asText());
    assertEquals("object", parameters.at("/properties/type/items/type").asText());
    assertEquals("string", parameters.at("/properties/type/items/properties/choice/anyOf/0/type").asText());
    assertEquals("integer", parameters.at("/properties/type/items/properties/choice/anyOf/1/type").asText());
    assertEquals("STRING", parameters.at("/properties/type/items/properties/choice/anyOf/0/enum/0").asText());
    assertEquals("STRING", parameters.at("/default/type").asText());
    assertEquals("An OBJECT with a type property", parameters.path("description").asText());
    assertEquals(Type.Known.OBJECT, schema.type().orElseThrow().knownEnum());
  }

  @Test
  void workspaceToolsUseJsonSchemaTypesInTheSerializedRequest() throws Exception {
    var tools = new WorkspaceToolProvider(new ConfirmationRegistry()).provide(
        RunRequest.builder().taskId("schema-test").workingDirectory(System.getProperty("java.io.tmpdir")).build());
    var request = LlmRequest.builder().model("test-model")
        .config(GenerateContentConfig.builder().tools(Tool.builder()
            .functionDeclarations(((FunctionTool) tools.get(0)).declaration().orElseThrow(),
                ((FunctionTool) tools.get(1)).declaration().orElseThrow()).build()).build()).build();
    var body = MAPPER.readTree(OpenAiChatCompletionsCodec.requestBody(request, true));
    var files = body.at("/tools/0/function");
    var terminal = body.at("/tools/1/function");
    assertEquals("files", files.path("name").asText());
    assertEquals("object", files.at("/parameters/type").asText());
    assertEquals("string", files.at("/parameters/properties/action/type").asText());
    assertEquals("string", files.at("/parameters/properties/path/type").asText());
    assertEquals("string", files.at("/parameters/properties/content/type").asText());
    assertEquals("terminal_exec", terminal.path("name").asText());
    assertEquals("object", terminal.at("/parameters/type").asText());
    assertEquals("string", terminal.at("/parameters/properties/command/type").asText());
  }

  @Test
  void requestKeepsTheFunctionCallAndTheFunctionResponseOfTheHistory() {
    Content call =
        Content.builder()
            .role("model")
            .parts(
                Part.builder()
                    .functionCall(
                        FunctionCall.builder()
                            .id("call-1")
                            .name("files")
                            .args(Map.of("path", "a.txt"))
                            .build())
                    .build())
            .build();
    Content result =
        Content.builder()
            .role("user")
            .parts(
                Part.builder()
                    .functionResponse(
                        FunctionResponse.builder()
                            .id("call-1")
                            .name("files")
                            .response(Map.of("path", "a.txt"))
                            .build())
                    .build())
            .build();
    LlmRequest request =
        LlmRequest.builder().model("m").contents(List.of(call, result)).build();

    List<Map<String, Object>> messages =
        messages(OpenAiChatCompletionsCodec.requestMap(request, true));

    assertEquals(2, messages.size());
    assertEquals("assistant", messages.get(0).get("role"));
    Map<String, Object> toolCall = map(listOfMaps(messages.get(0).get("tool_calls")).get(0));
    assertEquals("call-1", toolCall.get("id"));
    assertEquals("files", map(toolCall.get("function")).get("name"));
    assertEquals("{\"path\":\"a.txt\"}", map(toolCall.get("function")).get("arguments"));
    assertEquals("tool", messages.get(1).get("role"));
    assertEquals("call-1", messages.get(1).get("tool_call_id"));
    assertEquals("{\"path\":\"a.txt\"}", messages.get(1).get("content"));
  }

  @Test
  void streamMapsTheReasoningTextToThoughtParts() throws Exception {
    OpenAiChatCompletionsCodec.Stream stream = new OpenAiChatCompletionsCodec.Stream();

    LlmResponse first =
        only(
            stream.acceptLine(
                event(Map.of("role", "assistant", "reasoning_content", "Let me "))));
    Part firstPart = parts(first).get(0);
    assertEquals("Let me ", firstPart.text().orElseThrow());
    assertTrue(firstPart.thought().orElseThrow());
    assertEquals(true, first.partial().orElseThrow());

    stream.acceptLine(event(Map.of("reasoning_content", "think")));
    LlmResponse answer = only(stream.acceptLine(event(Map.of("content", "Hi"))));
    Part answerPart = parts(answer).get(0);
    assertEquals("Hi", answerPart.text().orElseThrow());
    assertFalse(answerPart.thought().orElse(false));

    List<LlmResponse> finished =
        stream.acceptLine(
            sse(Map.of("choices", List.of(Map.of("delta", Map.of(), "finish_reason", "stop")))));

    assertEquals(2, finished.size());
    LlmResponse commit = finished.get(0);
    assertFalse(commit.partial().orElse(false));
    List<Part> commitParts = parts(commit);
    assertEquals("Let me think", commitParts.get(0).text().orElseThrow());
    assertTrue(commitParts.get(0).thought().orElseThrow());
    assertEquals("Hi", commitParts.get(1).text().orElseThrow());
    assertEquals(
        FinishReason.Known.STOP,
        finished.get(1).finishReason().orElseThrow().knownEnum());
  }

  @Test
  void streamKeepsTheAccumulatedToolCallForTheFinalResponse() throws Exception {
    OpenAiChatCompletionsCodec.Stream stream = new OpenAiChatCompletionsCodec.Stream();

    Map<String, Object> openCall =
        Map.of(
            "index",
            0,
            "id",
            "call-1",
            "type",
            "function",
            "function",
            Map.of("name", "files", "arguments", "{\"path\":"));
    List<LlmResponse> open = stream.acceptLine(event(Map.of("tool_calls", List.of(openCall))));
    assertTrue(open.isEmpty());

    Map<String, Object> closedCall =
        Map.of("index", 0, "function", Map.of("arguments", "\"a.txt\"}"));
    List<LlmResponse> finished =
        stream.acceptLine(
            sse(
                Map.of(
                    "choices",
                    List.of(
                        Map.of(
                            "delta", Map.of("tool_calls", List.of(closedCall)),
                            "finish_reason",
                            "tool_calls")))));

    assertEquals(1, finished.size());
    FunctionCall call = parts(finished.get(0)).get(0).functionCall().orElseThrow();
    assertEquals("files", call.name().orElseThrow());
    assertEquals("call-1", call.id().orElseThrow());
    assertEquals(Map.of("path", "a.txt"), call.args().orElseThrow());
    assertEquals(
        FinishReason.Known.STOP,
        finished.get(0).finishReason().orElseThrow().knownEnum());
  }

  @Test
  void nonStreamingToolResponseKeepsReasoningWithTheCall() throws Exception {
    var stream = new OpenAiChatCompletionsCodec.Stream();
    var responses = stream.acceptBody(json(Map.of("choices", List.of(Map.of(
        "message", Map.of("role", "assistant", "reasoning_content", "Plan the read", "content", "Reading",
            "tool_calls", List.of(Map.of("id", "call-1", "function", Map.of("name", "files", "arguments", "{}")))),
        "finish_reason", "tool_calls")))));
    var response = only(responses);
    var request = LlmRequest.builder().model("m").contents(List.of(response.content().orElseThrow())).build();
    var message = messages(OpenAiChatCompletionsCodec.requestMap(request, false)).getFirst();
    assertEquals("Plan the read", message.get("reasoning_content"));
    assertEquals("Reading", message.get("content"));
    assertEquals("call-1", listOfMaps(message.get("tool_calls")).getFirst().get("id"));
  }

  @Test
  void nonStreamingBodyIsReadAsOneTurn() throws Exception {
    OpenAiChatCompletionsCodec.Stream stream = new OpenAiChatCompletionsCodec.Stream();
    String body =
        json(
            Map.of(
                "model",
                "m",
                "choices",
                List.of(
                    Map.of(
                        "message",
                        Map.of(
                            "role", "assistant",
                            "reasoning_content", "Let me think",
                            "content", "Hi"),
                        "finish_reason",
                        "stop"))));

    List<LlmResponse> responses = stream.acceptBody(body);

    assertEquals(2, responses.size());
    List<Part> commitParts = parts(responses.get(0));
    assertEquals("Let me think", commitParts.get(0).text().orElseThrow());
    assertTrue(commitParts.get(0).thought().orElseThrow());
    assertEquals("Hi", commitParts.get(1).text().orElseThrow());
    assertEquals(
        FinishReason.Known.STOP,
        responses.get(1).finishReason().orElseThrow().knownEnum());
  }

  private static Content content(String role, Part part) {
    return Content.builder().role(role).parts(part).build();
  }

  private static String event(Map<String, Object> delta) throws JsonProcessingException {
    return sse(Map.of("model", "m", "choices", List.of(Map.of("index", 0, "delta", delta))));
  }

  private static String sse(Object value) throws JsonProcessingException {
    return "data: " + MAPPER.writeValueAsString(value);
  }

  private static String json(Object value) throws JsonProcessingException {
    return MAPPER.writeValueAsString(value);
  }

  private static LlmResponse only(List<LlmResponse> responses) {
    assertEquals(1, responses.size());
    return responses.get(0);
  }

  private static List<Part> parts(LlmResponse response) {
    return response.content().orElseThrow().parts().orElseThrow();
  }

  private static List<Map<String, Object>> messages(Map<String, Object> body) {
    return listOfMaps(body.get("messages"));
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> listOfMaps(Object value) {
    return (List<Map<String, Object>>) value;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> map(Object value) {
    return (Map<String, Object>) value;
  }
}
