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

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class WebChatProviderTest
{
  private static final AiPrompt PROMPT = new AiPrompt("system rules", "user question");

  @Test
  public void testServiceDoesNotNeedAKey()
  {
    AiService web = AiService.WEB_CHAT;
    assertFalse(web.isApi());
    assertFalse(web.requiresKey());
    assertTrue(AiSettings.hasKey(web));
    assertSame(web, AiService.fromId("webchat"));
    assertTrue(web.getDefaultBaseUrl().startsWith("https://"));

    for (AiService service : AiService.values())
    {
      if (service != web)
      {
        assertTrue(service.isApi());
        assertTrue(service.requiresKey());
      }
    }
  }

  @Test
  public void testFactoryCreatesTheChatProvider()
  {
    AiProvider provider = AiProviders.create(AiService.WEB_CHAT, "", "", null, new JdkHttpTransport(), Duration.ofSeconds(5));
    WebChatProvider web = assertInstanceOf(WebChatProvider.class, provider);
    assertSame(AiService.WEB_CHAT, web.getService());
    assertEquals(AiService.WEB_CHAT.getDefaultBaseUrl(), web.getChatUrl());
    assertEquals("", web.getModel());

    web = assertInstanceOf(WebChatProvider.class, AiProviders.create(AiService.WEB_CHAT, "", "", "  https://chatgpt.com/  ", new JdkHttpTransport(), Duration.ofSeconds(5)));
    assertEquals("https://chatgpt.com/", web.getChatUrl());
  }

  @Test
  public void testAnswerComesFromTheHandler()
    throws Exception
  {
    WebChatProvider web = new WebChatProvider("https://chat.example/");
    AtomicReference<WebChatProvider.Request> seen = new AtomicReference<>();
    web.setAnswerHandler(request ->
    {
      seen.set(request);
      return "```sql\nselect 1\n```";
    });
    web.setStep(1, 2);

    String answer = web.complete(PROMPT);
    assertEquals("```sql\nselect 1\n```", answer);
    assertSame(PROMPT, seen.get().prompt());
    assertEquals("https://chat.example/", seen.get().chatUrl());
    assertEquals(1, seen.get().step());
    assertEquals(2, seen.get().steps());

    // the answer is cleaned up like the answer of an API
    assertEquals("select 1", SqlExtractor.extract(answer));
  }

  @Test
  public void testCancelledAndEmptyAnswers()
  {
    WebChatProvider web = new WebChatProvider("https://chat.example/");

    AiException ex = assertThrows(AiException.class, () -> web.complete(PROMPT));
    assertEquals(AiException.Kind.OTHER, ex.getKind(), "no window to ask");

    web.setAnswerHandler(request ->
    {
      throw new AiException(AiException.Kind.CANCELLED, "");
    });
    ex = assertThrows(AiException.class, () -> web.complete(PROMPT));
    assertEquals(AiException.Kind.CANCELLED, ex.getKind());

    web.setAnswerHandler(request -> "   ");
    ex = assertThrows(AiException.class, () -> web.complete(PROMPT));
    assertEquals(AiException.Kind.BAD_RESPONSE, ex.getKind());
  }

  @Test
  public void testNothingToCheck()
    throws Exception
  {
    WebChatProvider web = new WebChatProvider("https://chat.example/");
    // there is no window that could be shown, so these must not ask for an answer
    assertEquals("OK", web.ping());
    assertTrue(web.listModels().isEmpty());
  }

  @Test
  public void testChatText()
  {
    String text = PROMPT.toChatText();
    assertTrue(text.startsWith("system rules"));
    assertTrue(text.endsWith("user question"));
    assertEquals(PROMPT.toPreviewText(), text);
  }

  @Test
  public void testChatTextSaysWhatToAnswer()
  {
    // a single request: the answer is the SQL
    String single = WebChatProvider.buildChatText(PROMPT, 0, 0);
    assertTrue(single.contains(PROMPT.toChatText()), "the complete text of the request is part of it");
    assertTrue(single.contains("```sql"));
    assertFalse(single.contains("step 1 of 2"));
    assertTrue(single.trim().endsWith("No text outside the code block."), "the reminder is the last thing the chat reads");

    // the first request of a large schema only asks for the names of the tables
    String step1 = WebChatProvider.buildChatText(PROMPT, 1, 2);
    assertTrue(step1.contains(PROMPT.toChatText()));
    assertTrue(step1.contains("step 1 of 2"));
    assertTrue(step1.contains("Do NOT answer the final question yet"));
    assertTrue(step1.contains("names of the tables"));
    assertFalse(step1.contains("```sql"), "the chat must not be asked for SQL in the first step");

    // the second one asks for the SQL
    String step2 = WebChatProvider.buildChatText(PROMPT, 2, 2);
    assertTrue(step2.contains(PROMPT.toChatText()));
    assertTrue(step2.contains("step 2 of 2"));
    assertTrue(step2.contains("```sql"));
  }

  @Test
  public void testRequestCreatesTheChatText()
  {
    WebChatProvider.Request request = new WebChatProvider.Request(PROMPT, "https://chat.example/", 1, 2);
    assertEquals(WebChatProvider.buildChatText(PROMPT, 1, 2), request.toChatText());
  }
}
