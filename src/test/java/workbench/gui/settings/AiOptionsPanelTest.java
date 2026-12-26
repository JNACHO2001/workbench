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
package workbench.gui.settings;

import workbench.WbTestCase;

import workbench.ai.AiService;
import workbench.ai.AiSettings;
import workbench.resource.Settings;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class AiOptionsPanelTest
  extends WbTestCase
{
  public AiOptionsPanelTest()
  {
    super("AiOptionsPanelTest");
  }

  @AfterEach
  public void tearDown()
  {
    Settings settings = Settings.getInstance();
    settings.removeProperty("workbench.ai.service");
    for (AiService service : AiService.values())
    {
      settings.removeProperty("workbench.ai." + service.getId() + ".key");
      settings.removeProperty("workbench.ai." + service.getId() + ".model");
    }
  }

  @Test
  public void testRestoreAndSaveKeepTheValues()
  {
    AiSettings.setDefaultService(AiService.GEMINI);
    AiSettings.setKey(AiService.OPENAI, "key-one");
    AiSettings.setModel(AiService.OPENAI, "model-one");
    AiSettings.setKey(AiService.DEEPSEEK, "key-two");

    AiOptionsPanel panel = new AiOptionsPanel();
    panel.restoreSettings();
    panel.saveSettings();
    panel.dispose();

    assertSame(AiService.GEMINI, AiSettings.getDefaultService());
    assertEquals("key-one", AiSettings.getKey(AiService.OPENAI));
    assertEquals("model-one", AiSettings.getModel(AiService.OPENAI));
    assertEquals("key-two", AiSettings.getKey(AiService.DEEPSEEK));
    assertFalse(AiSettings.hasKey(AiService.ANTHROPIC));
    assertEquals(AiService.ANTHROPIC.getDefaultModel(), AiSettings.getModel(AiService.ANTHROPIC));
  }

  @Test
  public void testChatAddressIsKept()
  {
    AiSettings.setBaseUrl(AiService.WEB_CHAT, "https://chatgpt.com/");
    try
    {
      AiOptionsPanel panel = new AiOptionsPanel();
      panel.restoreSettings();
      panel.saveSettings();
      panel.dispose();
      assertEquals("https://chatgpt.com/", AiSettings.getBaseUrl(AiService.WEB_CHAT));
      // there is no key and no model for the chat in the browser
      assertTrue(AiSettings.hasKey(AiService.WEB_CHAT));
      assertEquals("", Settings.getInstance().getProperty("workbench.ai.webchat.key", ""));
      assertEquals("", Settings.getInstance().getProperty("workbench.ai.webchat.model", ""));
    }
    finally
    {
      AiSettings.setBaseUrl(AiService.WEB_CHAT, "");
    }
  }
}
