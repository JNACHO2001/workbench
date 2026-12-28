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

import workbench.WbTestCase;

import workbench.resource.Settings;

import workbench.db.ConnectionProfile;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class AiSettingsTest
  extends WbTestCase
{
  private static final String SECRET = "sk-secret-key-0123456789";

  public AiSettingsTest()
  {
    super("AiSettingsTest");
  }

  @BeforeEach
  public void setUp()
  {
    clean();
  }

  @AfterEach
  public void tearDown()
  {
    clean();
  }

  private void clean()
  {
    Settings settings = Settings.getInstance();
    settings.removeProperty(AiSettings.PROP_DEFAULT_SERVICE);
    settings.removeProperty(AiSettings.PROP_TIMEOUT);
    for (AiService service : AiService.values())
    {
      settings.removeProperty(AiSettings.PROP_PREFIX + service.getId() + ".key");
      settings.removeProperty(AiSettings.PROP_PREFIX + service.getId() + ".model");
      settings.removeProperty(AiSettings.PROP_PREFIX + service.getId() + ".url");
    }
  }

  @Test
  public void testKeyIsStoredProtected()
  {
    assertFalse(AiSettings.hasKey(AiService.OPENAI));
    assertEquals("", AiSettings.getKey(AiService.OPENAI));

    AiSettings.setKey(AiService.OPENAI, "  " + SECRET + "  ");
    assertTrue(AiSettings.hasKey(AiService.OPENAI));
    assertEquals(SECRET, AiSettings.getKey(AiService.OPENAI));

    String stored = Settings.getInstance().getProperty(AiSettings.PROP_PREFIX + "openai.key", "");
    assertFalse(stored.isEmpty());
    assertFalse(stored.contains(SECRET), "the key must not be written as plain text");
    assertTrue(stored.startsWith(ConnectionProfile.CRYPT_PREFIX));
  }

  @Test
  public void testKeysOfTheServicesAreIndependent()
  {
    AiSettings.setKey(AiService.OPENAI, "key-openai");
    AiSettings.setKey(AiService.DEEPSEEK, "key-deepseek");
    assertEquals("key-openai", AiSettings.getKey(AiService.OPENAI));
    assertEquals("key-deepseek", AiSettings.getKey(AiService.DEEPSEEK));
    assertEquals("", AiSettings.getKey(AiService.GEMINI));
  }

  @Test
  public void testBlankKeyRemovesTheKey()
  {
    AiSettings.setKey(AiService.GEMINI, SECRET);
    assertTrue(AiSettings.hasKey(AiService.GEMINI));
    AiSettings.setKey(AiService.GEMINI, "   ");
    assertFalse(AiSettings.hasKey(AiService.GEMINI));
    assertEquals("", AiSettings.getKey(AiService.GEMINI));
  }

  @Test
  public void testKeyWrittenByHand()
  {
    assertEquals(SECRET, AiSettings.decodeKey("  " + SECRET + " "));
    assertEquals("", AiSettings.decodeKey(null));
    assertEquals("", AiSettings.decodeKey(""));
  }

  @Test
  public void testEncodeDecode()
  {
    String encoded = AiSettings.encodeKey(SECRET);
    assertNotEquals(SECRET, encoded);
    assertEquals(SECRET, AiSettings.decodeKey(encoded));
    assertEquals("", AiSettings.encodeKey(" "));
    assertEquals("", AiSettings.encodeKey(null));
  }

  @Test
  public void testModel()
  {
    assertEquals(AiService.ANTHROPIC.getDefaultModel(), AiSettings.getModel(AiService.ANTHROPIC));

    AiSettings.setModel(AiService.ANTHROPIC, "  my-model ");
    assertEquals("my-model", AiSettings.getModel(AiService.ANTHROPIC));
    assertEquals(AiService.OPENAI.getDefaultModel(), AiSettings.getModel(AiService.OPENAI));

    AiSettings.setModel(AiService.ANTHROPIC, "");
    assertEquals(AiService.ANTHROPIC.getDefaultModel(), AiSettings.getModel(AiService.ANTHROPIC));

    // the default model is not stored, so that a better default of a later version is used
    AiSettings.setModel(AiService.GEMINI, AiService.GEMINI.getDefaultModel());
    assertEquals("", Settings.getInstance().getProperty(AiSettings.PROP_PREFIX + "gemini.model", ""));
  }

  @Test
  public void testDefaultService()
  {
    assertSame(AiService.ANTHROPIC, AiSettings.getDefaultService());
    AiSettings.setDefaultService(AiService.DEEPSEEK);
    assertSame(AiService.DEEPSEEK, AiSettings.getDefaultService());

    Settings.getInstance().setProperty(AiSettings.PROP_DEFAULT_SERVICE, "nonsense");
    assertSame(AiService.ANTHROPIC, AiSettings.getDefaultService());
  }

  @Test
  public void testBaseUrl()
  {
    assertEquals(AiService.OPENAI.getDefaultBaseUrl(), AiSettings.getBaseUrl(AiService.OPENAI));
    Settings.getInstance().setProperty(AiSettings.PROP_PREFIX + "openai.url", " http://proxy.local:8080 ");
    assertEquals("http://proxy.local:8080", AiSettings.getBaseUrl(AiService.OPENAI));
    assertEquals(AiService.GEMINI.getDefaultBaseUrl(), AiSettings.getBaseUrl(AiService.GEMINI));
  }

  @Test
  public void testTimeout()
  {
    assertEquals(Duration.ofSeconds(60), AiSettings.getTimeout());
    Settings.getInstance().setProperty(AiSettings.PROP_TIMEOUT, 120);
    assertEquals(Duration.ofSeconds(120), AiSettings.getTimeout());
    Settings.getInstance().setProperty(AiSettings.PROP_TIMEOUT, 1);
    assertEquals(Duration.ofSeconds(5), AiSettings.getTimeout());
    Settings.getInstance().setProperty(AiSettings.PROP_TIMEOUT, 99999);
    assertEquals(Duration.ofSeconds(600), AiSettings.getTimeout());
  }

  @Test
  public void testProviderFromSettings()
    throws Exception
  {
    AiSettings.setKey(AiService.DEEPSEEK, SECRET);
    AiSettings.setModel(AiService.DEEPSEEK, "special");
    AiProvider provider = AiProviders.create(AiService.DEEPSEEK);
    assertEquals(AiService.DEEPSEEK, provider.getService());
    assertEquals("special", provider.getModel());
  }

  @Test
  public void testChatInTheBrowserNeedsNoKey()
  {
    assertTrue(AiSettings.hasKey(AiService.WEB_CHAT));
    assertEquals(AiService.WEB_CHAT.getDefaultBaseUrl(), AiSettings.getBaseUrl(AiService.WEB_CHAT));

    AiSettings.setBaseUrl(AiService.WEB_CHAT, "  https://chatgpt.com/  ");
    assertEquals("https://chatgpt.com/", AiSettings.getBaseUrl(AiService.WEB_CHAT));

    // the standard address is not stored, so that a later change of the standard is used
    AiSettings.setBaseUrl(AiService.WEB_CHAT, AiService.WEB_CHAT.getDefaultBaseUrl());
    assertEquals(AiService.WEB_CHAT.getDefaultBaseUrl(), AiSettings.getBaseUrl(AiService.WEB_CHAT));
    assertEquals("", Settings.getInstance().getProperty(AiSettings.PROP_PREFIX + "webchat.url", ""));

    AiSettings.setBaseUrl(AiService.WEB_CHAT, "https://chatgpt.com/");
    AiSettings.setBaseUrl(AiService.WEB_CHAT, "  ");
    assertEquals(AiService.WEB_CHAT.getDefaultBaseUrl(), AiSettings.getBaseUrl(AiService.WEB_CHAT));
  }

  @Test
  public void testAnyKey()
  {
    // the chat in the browser does not count, unless the user chose it: otherwise the schema would be read
    // in the background for everybody who has not configured anything
    assertFalse(AiSettings.hasAnyKey());

    AiSettings.setKey(AiService.OPENAI, "some-key");
    assertTrue(AiSettings.hasAnyKey());
    AiSettings.setKey(AiService.OPENAI, "");
    assertFalse(AiSettings.hasAnyKey());

    AiSettings.setDefaultService(AiService.WEB_CHAT);
    assertTrue(AiSettings.hasAnyKey());
  }
}
