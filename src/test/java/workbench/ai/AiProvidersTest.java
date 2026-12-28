/*
 * This file is part of SQL Workbench/J, https://www.sql-workbench.eu
 *
 * Copyright 2002-2026 Thomas Kellerer
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package workbench.ai;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import workbench.WbTestCase;

import workbench.ai.HttpTransport.HttpReply;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the format of the requests and answers of every service, without a network connection.
 */
public class AiProvidersTest
  extends WbTestCase
{
  private static final String KEY = "test-key-1234567890";
  private static final AiPrompt PROMPT = new AiPrompt("system \"rules\"\nline 2", "user \\ text\n\u00f1 select 'x'");
  private static final Duration TIMEOUT = Duration.ofSeconds(5);

  public AiProvidersTest()
  {
    super("AiProvidersTest");
  }

  /** Remembers the last request and returns a prepared answer */
  private static class FakeTransport
    implements HttpTransport
  {
    String method;
    String url;
    Map<String, String> headers;
    String body;
    final AtomicInteger calls = new AtomicInteger();
    private final HttpReply reply;
    private final IOException error;
    private final boolean interrupted;

    FakeTransport(int status, String body)
    {
      this.reply = new HttpReply(status, body);
      this.error = null;
      this.interrupted = false;
    }

    FakeTransport(IOException error)
    {
      this.reply = null;
      this.error = error;
      this.interrupted = false;
    }

    FakeTransport(boolean interrupted)
    {
      this.reply = null;
      this.error = null;
      this.interrupted = interrupted;
    }

    @Override
    public HttpReply send(String method, String url, Map<String, String> headers, String body, Duration timeout)
      throws IOException, InterruptedException
    {
      calls.incrementAndGet();
      this.method = method;
      this.url = url;
      this.headers = headers;
      this.body = body;
      if (interrupted) throw new InterruptedException("cancelled");
      if (error != null) throw error;
      return reply;
    }
  }

  private static AiProvider provider(AiService service, HttpTransport transport)
  {
    return AiProviders.create(service, KEY, "my-model", null, transport, TIMEOUT);
  }

  // ---- the requests

  @Test
  public void testAnthropicRequest()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200,
      "{\"content\":[{\"type\":\"text\",\"text\":\"```sql\\nselect 1;\\n```\"}],\"stop_reason\":\"end_turn\"}");
    String answer = provider(AiService.ANTHROPIC, transport).complete(PROMPT);

    assertEquals("```sql\nselect 1;\n```", answer);
    assertEquals("POST", transport.method);
    assertEquals("https://api.anthropic.com/v1/messages", transport.url);
    assertEquals(KEY, transport.headers.get("x-api-key"));
    assertEquals("2023-06-01", transport.headers.get("anthropic-version"));
    assertEquals("application/json", transport.headers.get("content-type"));

    Object json = JsonText.parseOrNull(transport.body);
    assertNotNull(json, transport.body);
    assertEquals("my-model", JsonText.stringAt(json, "model"));
    assertEquals(PROMPT.getSystem(), JsonText.stringAt(json, "system"));
    assertEquals("user", JsonText.stringAt(json, "messages", 0, "role"));
    assertEquals(PROMPT.getUser(), JsonText.stringAt(json, "messages", 0, "content"));
    assertEquals(4096L, JsonText.at(json, "max_tokens"));
  }

  @Test
  public void testOpenAiRequest()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"select 2;\"}}]}");
    String answer = provider(AiService.OPENAI, transport).complete(PROMPT);

    assertEquals("select 2;", answer);
    assertEquals("https://api.openai.com/v1/chat/completions", transport.url);
    assertEquals("Bearer " + KEY, transport.headers.get("Authorization"));

    Object json = JsonText.parseOrNull(transport.body);
    assertEquals("my-model", JsonText.stringAt(json, "model"));
    assertEquals("system", JsonText.stringAt(json, "messages", 0, "role"));
    assertEquals(PROMPT.getSystem(), JsonText.stringAt(json, "messages", 0, "content"));
    assertEquals("user", JsonText.stringAt(json, "messages", 1, "role"));
    assertEquals(PROMPT.getUser(), JsonText.stringAt(json, "messages", 1, "content"));
    assertNull(JsonText.at(json, "max_tokens"), "newer models do not accept max_tokens");
    assertNull(JsonText.at(json, "temperature"));
  }

  @Test
  public void testDeepSeekUsesTheFormatOfOpenAi()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200, "{\"choices\":[{\"message\":{\"content\":\"select 3;\"}}]}");
    String answer = provider(AiService.DEEPSEEK, transport).complete(PROMPT);

    assertEquals("select 3;", answer);
    assertEquals("https://api.deepseek.com/chat/completions", transport.url);
    assertEquals("Bearer " + KEY, transport.headers.get("Authorization"));
    Object json = JsonText.parseOrNull(transport.body);
    assertEquals(PROMPT.getUser(), JsonText.stringAt(json, "messages", 1, "content"));
  }

  @Test
  public void testGeminiRequest()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200,
      "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"select\"},{\"text\":\" 4;\"}],\"role\":\"model\"},\"finishReason\":\"STOP\"}]}");
    String answer = provider(AiService.GEMINI, transport).complete(PROMPT);

    assertEquals("select 4;", answer);
    assertEquals("https://generativelanguage.googleapis.com/v1beta/models/my-model:generateContent", transport.url);
    assertEquals(KEY, transport.headers.get("x-goog-api-key"));
    assertFalse(transport.url.contains(KEY), "the key must not be part of the address");

    Object json = JsonText.parseOrNull(transport.body);
    assertEquals(PROMPT.getSystem(), JsonText.stringAt(json, "systemInstruction", "parts", 0, "text"));
    assertEquals("user", JsonText.stringAt(json, "contents", 0, "role"));
    assertEquals(PROMPT.getUser(), JsonText.stringAt(json, "contents", 0, "parts", 0, "text"));
  }

  @Test
  public void testGeminiModelNameWithPrefix()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200, "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"x\"}]}}]}");
    AiProvider gemini = AiProviders.create(AiService.GEMINI, KEY, "models/gemini-flash", null, transport, TIMEOUT);
    gemini.complete(PROMPT);
    assertTrue(transport.url.endsWith("/v1beta/models/gemini-flash:generateContent"), transport.url);
  }

  @Test
  public void testGeminiInvalidModelName()
  {
    FakeTransport transport = new FakeTransport(200, "{}");
    AiProvider gemini = AiProviders.create(AiService.GEMINI, KEY, "bad name/../x", null, transport, TIMEOUT);
    AiException ex = assertThrows(AiException.class, () -> gemini.complete(PROMPT));
    assertEquals(AiException.Kind.MODEL_NOT_FOUND, ex.getKind());
    assertEquals(0, transport.calls.get());
  }

  @Test
  public void testAlternativeAddress()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200, "{\"choices\":[{\"message\":{\"content\":\"x\"}}]}");
    AiProvider openai = AiProviders.create(AiService.OPENAI, KEY, "m", "http://proxy.example.com:8080/", transport, TIMEOUT);
    openai.complete(PROMPT);
    assertEquals("http://proxy.example.com:8080/v1/chat/completions", transport.url);
  }

  // ---- the answers

  @Test
  public void testAnthropicAnswerWithSeveralBlocks()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200,
      "{\"content\":[{\"type\":\"thinking\",\"thinking\":\"hmm\"},{\"type\":\"text\",\"text\":\"select \"},{\"type\":\"text\",\"text\":\"5;\"}]}");
    assertEquals("select 5;", provider(AiService.ANTHROPIC, transport).complete(PROMPT));
  }

  @Test
  public void testOpenAiAnswerAsListOfParts()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200, "{\"choices\":[{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"select 6;\"}]}}]}");
    assertEquals("select 6;", provider(AiService.OPENAI, transport).complete(PROMPT));
  }

  @Test
  public void testAnswerWithoutText()
  {
    assertBadResponse(AiService.ANTHROPIC, 200, "{\"content\":[]}");
    assertBadResponse(AiService.OPENAI, 200, "{\"choices\":[{\"message\":{\"content\":null,\"refusal\":\"no\"}}]}");
    assertBadResponse(AiService.OPENAI, 200, "{\"choices\":[]}");
    assertBadResponse(AiService.GEMINI, 200, "{\"candidates\":[]}");
    assertBadResponse(AiService.DEEPSEEK, 200, "{\"choices\":[{\"message\":{\"content\":\"   \"}}]}");
  }

  @Test
  public void testAnswerThatIsNotJson()
  {
    assertBadResponse(AiService.OPENAI, 200, "<html>Welcome to the captive portal</html>");
    assertBadResponse(AiService.GEMINI, 200, "");
  }

  @Test
  public void testGeminiBlockedRequest()
  {
    FakeTransport transport = new FakeTransport(200, "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
    AiException ex = assertThrows(AiException.class, () -> provider(AiService.GEMINI, transport).complete(PROMPT));
    assertEquals(AiException.Kind.BAD_RESPONSE, ex.getKind());
    assertTrue(ex.getDetail().contains("SAFETY"));
  }

  private void assertBadResponse(AiService service, int status, String body)
  {
    FakeTransport transport = new FakeTransport(status, body);
    AiException ex = assertThrows(AiException.class, () -> provider(service, transport).complete(PROMPT), service + ": " + body);
    assertEquals(AiException.Kind.BAD_RESPONSE, ex.getKind(), service + ": " + body);
  }

  // ---- the errors

  private AiException fail(AiService service, int status, String body)
  {
    FakeTransport transport = new FakeTransport(status, body);
    return assertThrows(AiException.class, () -> provider(service, transport).complete(PROMPT));
  }

  @Test
  public void testStatusCodes()
  {
    String body = "{\"error\":{\"message\":\"Something happened\"}}";
    for (AiService service : AiService.values())
    {
      if (!service.isApi()) continue;
      assertEquals(AiException.Kind.BAD_KEY, fail(service, 401, body).getKind(), service.toString());
      assertEquals(AiException.Kind.BAD_KEY, fail(service, 403, body).getKind(), service.toString());
      assertEquals(AiException.Kind.MODEL_NOT_FOUND, fail(service, 404, body).getKind(), service.toString());
      assertEquals(AiException.Kind.RATE_LIMIT, fail(service, 429, body).getKind(), service.toString());
      assertEquals(AiException.Kind.RATE_LIMIT, fail(service, 402, body).getKind(), service.toString());
      assertEquals(AiException.Kind.SERVER, fail(service, 500, body).getKind(), service.toString());
      assertEquals(AiException.Kind.SERVER, fail(service, 529, body).getKind(), service.toString());
      assertEquals(AiException.Kind.OTHER, fail(service, 400, body).getKind(), service.toString());
    }
  }

  @Test
  public void testErrorMessageOfTheService()
  {
    AiException ex = fail(AiService.OPENAI, 429, "{\"error\":{\"message\":\"You exceeded your current quota\",\"type\":\"insufficient_quota\"}}");
    assertEquals(429, ex.getHttpStatus());
    assertEquals("You exceeded your current quota", ex.getDetail());

    AiException anthropic = fail(AiService.ANTHROPIC, 401,
      "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}");
    assertEquals("invalid x-api-key", anthropic.getDetail());

    AiException plain = fail(AiService.DEEPSEEK, 502, "Bad   Gateway\n\n");
    assertEquals(AiException.Kind.SERVER, plain.getKind());
    assertEquals("Bad Gateway", plain.getDetail());
  }

  @Test
  public void testLongErrorMessageIsCut()
  {
    AiException ex = fail(AiService.OPENAI, 500, "{\"error\":{\"message\":\"" + "x".repeat(5000) + "\"}}");
    assertTrue(ex.getDetail().length() < 400);
    assertTrue(ex.getDetail().endsWith("..."));
  }

  @Test
  public void testUnknownModelReportedAsBadRequest()
  {
    AiException ex = fail(AiService.DEEPSEEK, 400, "{\"error\":{\"message\":\"Model Not Exist\"}}");
    assertEquals(AiException.Kind.MODEL_NOT_FOUND, ex.getKind());
  }

  @Test
  public void testGeminiInvalidKeyIsReportedAsBadRequest()
  {
    AiException ex = fail(AiService.GEMINI, 400,
      "{\"error\":{\"code\":400,\"message\":\"API key not valid. Please pass a valid API key.\",\"status\":\"INVALID_ARGUMENT\"}}");
    assertEquals(AiException.Kind.BAD_KEY, ex.getKind());
  }

  @Test
  public void testTheKeyIsNeverShown()
  {
    AiException ex = fail(AiService.OPENAI, 401, "{\"error\":{\"message\":\"Incorrect API key provided: " + KEY + ".\"}}");
    assertFalse(ex.getDetail().contains(KEY), ex.getDetail());
    assertFalse(ex.getMessage().contains(KEY));
    assertTrue(ex.getDetail().contains("***"));
  }

  @Test
  public void testNoKey()
  {
    FakeTransport transport = new FakeTransport(200, "{}");
    for (AiService service : AiService.values())
    {
      if (!service.isApi()) continue;
      AiProvider noKey = AiProviders.create(service, "  ", "model", null, transport, TIMEOUT);
      AiException ex = assertThrows(AiException.class, () -> noKey.complete(PROMPT));
      assertEquals(AiException.Kind.NO_KEY, ex.getKind());
      ex = assertThrows(AiException.class, noKey::listModels);
      assertEquals(AiException.Kind.NO_KEY, ex.getKind());
    }
    assertEquals(0, transport.calls.get(), "nothing may be sent without a key");
  }

  @Test
  public void testNoModel()
  {
    FakeTransport transport = new FakeTransport(200, "{}");
    AiProvider noModel = AiProviders.create(AiService.OPENAI, KEY, " ", null, transport, TIMEOUT);
    AiException ex = assertThrows(AiException.class, () -> noModel.complete(PROMPT));
    assertEquals(AiException.Kind.MODEL_NOT_FOUND, ex.getKind());
    assertEquals(0, transport.calls.get());
  }

  @Test
  public void testNetworkProblems()
  {
    FakeTransport refused = new FakeTransport(new ConnectException("Connection refused"));
    AiException ex = assertThrows(AiException.class, () -> provider(AiService.OPENAI, refused).complete(PROMPT));
    assertEquals(AiException.Kind.NETWORK, ex.getKind());
    assertTrue(ex.getDetail().contains("Connection refused"));

    FakeTransport timeout = new FakeTransport(new HttpTimeoutException("request timed out"));
    ex = assertThrows(AiException.class, () -> provider(AiService.OPENAI, timeout).complete(PROMPT));
    assertEquals(AiException.Kind.TIMEOUT, ex.getKind());
  }

  @Test
  public void testCancelledRequest()
  {
    FakeTransport cancelled = new FakeTransport(true);
    try
    {
      AiException ex = assertThrows(AiException.class, () -> provider(AiService.GEMINI, cancelled).complete(PROMPT));
      assertEquals(AiException.Kind.CANCELLED, ex.getKind());
      assertTrue(Thread.currentThread().isInterrupted(), "the interrupt must not get lost");
    }
    finally
    {
      Thread.interrupted();
    }
  }

  // ---- the list of models

  @Test
  public void testListModelsAnthropic()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200, "{\"data\":[{\"id\":\"claude-b\"},{\"id\":\"claude-a\"}],\"has_more\":false}");
    List<String> models = provider(AiService.ANTHROPIC, transport).listModels();
    assertEquals(List.of("claude-a", "claude-b"), models);
    assertEquals("GET", transport.method);
    assertEquals("https://api.anthropic.com/v1/models?limit=100", transport.url);
    assertEquals(KEY, transport.headers.get("x-api-key"));
    assertNull(transport.body);
  }

  @Test
  public void testListModelsOpenAiLeavesOutModelsThatCanNotChat()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200,
      "{\"data\":[{\"id\":\"gpt-x\"},{\"id\":\"text-embedding-3-small\"},{\"id\":\"whisper-1\"},{\"id\":\"dall-e-3\"},{\"id\":\"gpt-y-mini\"},{\"id\":\"tts-1\"}]}");
    assertEquals(List.of("gpt-x", "gpt-y-mini"), provider(AiService.OPENAI, transport).listModels());
    assertEquals("https://api.openai.com/v1/models", transport.url);
  }

  @Test
  public void testListModelsDeepSeekIsNotFiltered()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200, "{\"data\":[{\"id\":\"deepseek-flash\"},{\"id\":\"deepseek-v4-pro\"}]}");
    assertEquals(List.of("deepseek-flash", "deepseek-v4-pro"), provider(AiService.DEEPSEEK, transport).listModels());
    assertEquals("https://api.deepseek.com/models", transport.url);
  }

  @Test
  public void testListModelsGemini()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200,
      "{\"models\":[" +
        "{\"name\":\"models/gemini-b\",\"supportedGenerationMethods\":[\"generateContent\",\"countTokens\"]}," +
        "{\"name\":\"models/embedding-1\",\"supportedGenerationMethods\":[\"embedContent\"]}," +
        "{\"name\":\"models/gemini-a\",\"supportedGenerationMethods\":[\"generateContent\"]}]}");
    assertEquals(List.of("gemini-a", "gemini-b"), provider(AiService.GEMINI, transport).listModels());
    assertEquals("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000", transport.url);
    assertEquals(KEY, transport.headers.get("x-goog-api-key"));
  }

  @Test
  public void testListModelsWithBadKey()
  {
    FakeTransport transport = new FakeTransport(401, "{\"error\":{\"message\":\"bad key\"}}");
    AiException ex = assertThrows(AiException.class, () -> provider(AiService.OPENAI, transport).listModels());
    assertEquals(AiException.Kind.BAD_KEY, ex.getKind());
  }

  @Test
  public void testPing()
    throws Exception
  {
    FakeTransport transport = new FakeTransport(200, "{\"choices\":[{\"message\":{\"content\":\"OK\"}}]}");
    assertEquals("OK", provider(AiService.OPENAI, transport).ping());
    assertEquals("ping", JsonText.stringAt(JsonText.parseOrNull(transport.body), "messages", 1, "content"));
  }

  @Test
  public void testServices()
  {
    assertEquals(5, AiService.values().length);
    assertSame(AiService.OPENAI, AiService.fromId(" OpenAI "));
    assertNull(AiService.fromId("nothing"));
    assertNull(AiService.fromId(null));
    for (AiService service : AiService.values())
    {
      assertSame(service, AiService.fromId(service.getId()));
      if (!service.isApi()) continue;
      assertFalse(service.getDefaultModel().isEmpty());
      assertTrue(service.getDefaultBaseUrl().startsWith("https://"));
    }
  }
}
