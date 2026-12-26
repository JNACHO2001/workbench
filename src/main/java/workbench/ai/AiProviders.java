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

/**
 * Creates the connection to an AI service.
 */
public class AiProviders
{
  private AiProviders()
  {
  }

  /**
   * Creates the provider for a service using the key, model and address that are stored in the configuration.
   */
  public static AiProvider create(AiService service)
  {
    return create(service, AiSettings.getKey(service), AiSettings.getModel(service), AiSettings.getBaseUrl(service),
                  new JdkHttpTransport(), AiSettings.getTimeout());
  }

  /**
   * Creates the provider with explicit values, e.g. to test a key that was just typed and is not saved yet.
   *
   * @param baseUrl  the address of the service, null to use the standard address
   */
  public static AiProvider create(AiService service, String apiKey, String model, String baseUrl, HttpTransport transport, Duration timeout)
  {
    switch (service.getProtocol())
    {
      case ANTHROPIC:
        return new AnthropicProvider(apiKey, model, baseUrl, transport, timeout);
      case WEB:
        return new WebChatProvider(baseUrl == null || baseUrl.isBlank() ? service.getDefaultBaseUrl() : baseUrl.trim());
      case GEMINI:
        return new GeminiProvider(apiKey, model, baseUrl, transport, timeout);
      default:
        return new OpenAiProvider(service, apiKey, model, baseUrl, transport, timeout);
    }
  }
}
