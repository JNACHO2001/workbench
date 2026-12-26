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

import workbench.resource.ResourceMgr;

/**
 * The AI services that can be used to generate SQL.
 * <br/>
 * The names of the models change often. The default model is only a suggestion: the user can type any
 * model name in the configuration, or load the list of available models from the service.
 */
public enum AiService
{
  ANTHROPIC("anthropic", "Claude (Anthropic)", Protocol.ANTHROPIC, "https://api.anthropic.com", "/v1", "claude-sonnet-5-5"),
  OPENAI("openai", "ChatGPT (OpenAI)", Protocol.OPENAI, "https://api.openai.com", "/v1", "gpt-6.2-sol"),
  GEMINI("gemini", "Gemini (Google)", Protocol.GEMINI, "https://generativelanguage.googleapis.com", "/v1beta", "gemini-3.6-flash"),
  DEEPSEEK("deepseek", "DeepSeek", Protocol.OPENAI, "https://api.deepseek.com", "", "deepseek-flash"),
  /**
   * No API: the text is copied to the clipboard and the user pastes it into a chat in the browser,
   * then pastes the answer back. The "base URL" is the address of the chat.
   */
  WEB_CHAT("webchat", "Browser chat", Protocol.WEB, "https://claude.ai/new", "", "");

  /**
   * The format that is used to talk to the service.
   * DeepSeek uses the same format as OpenAI, only the address and the key are different.
   */
  public enum Protocol
  {
    ANTHROPIC,
    OPENAI,
    GEMINI,
    /** No service: the user copies the text to a chat in the browser by hand */
    WEB
  }

  private final String id;
  private final String displayName;
  private final Protocol protocol;
  private final String defaultBaseUrl;
  private final String apiPath;
  private final String defaultModel;

  AiService(String id, String displayName, Protocol protocol, String defaultBaseUrl, String apiPath, String defaultModel)
  {
    this.id = id;
    this.displayName = displayName;
    this.protocol = protocol;
    this.defaultBaseUrl = defaultBaseUrl;
    this.apiPath = apiPath;
    this.defaultModel = defaultModel;
  }

  /**
   * The id that is used in the configuration file, e.g. <tt>anthropic</tt>.
   */
  public String getId()
  {
    return id;
  }

  public String getDisplayName()
  {
    // the name of the other services is the name of a product, only this one has to be translated
    if (this == WEB_CHAT) return ResourceMgr.getString("LblAiServiceWebChat");
    return displayName;
  }

  /**
   * Checks if the service is reached through a programming interface (API). If not, the user has to copy
   * the text to a chat and the answer back.
   */
  public boolean isApi()
  {
    return protocol != Protocol.WEB;
  }

  /**
   * Checks if a key is needed to use the service.
   */
  public boolean requiresKey()
  {
    return isApi();
  }

  public Protocol getProtocol()
  {
    return protocol;
  }

  public String getDefaultBaseUrl()
  {
    return defaultBaseUrl;
  }

  /**
   * The part of the address between the host and the name of the operation, e.g. <tt>/v1</tt>.
   */
  public String getApiPath()
  {
    return apiPath;
  }

  public String getDefaultModel()
  {
    return defaultModel;
  }

  /**
   * Finds a service by its id.
   *
   * @return the service, or null if the id is unknown
   */
  public static AiService fromId(String id)
  {
    if (id == null) return null;
    for (AiService service : values())
    {
      if (service.id.equalsIgnoreCase(id.trim())) return service;
    }
    return null;
  }

  @Override
  public String toString()
  {
    return getDisplayName();
  }
}
