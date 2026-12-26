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

import workbench.resource.Settings;

import workbench.db.ConnectionProfile;

import workbench.util.GlobalPasswordManager;
import workbench.util.StringUtil;
import workbench.util.WbDesCipher;

/**
 * The configuration of the AI assistant: which service is used, the key and the model for each service.
 * <br/>
 * The API keys are stored in the configuration directory of the user, never in the program or the repository.
 * They are protected in the same way as the passwords of the connection profiles: without a master password
 * they are only obfuscated, with a master password they are encrypted. A key is never written to the log.
 */
public class AiSettings
{
  static final String PROP_PREFIX = "workbench.ai.";
  static final String PROP_DEFAULT_SERVICE = PROP_PREFIX + "service";
  static final String PROP_TIMEOUT = PROP_PREFIX + "timeout.seconds";
  static final String PROP_PRELOAD = PROP_PREFIX + "preload.schema";
  static final int DEFAULT_TIMEOUT_SECONDS = 60;
  private static final int MIN_TIMEOUT_SECONDS = 5;
  private static final int MAX_TIMEOUT_SECONDS = 600;

  private AiSettings()
  {
  }

  private static String property(AiService service, String name)
  {
    return PROP_PREFIX + service.getId() + "." + name;
  }

  /**
   * The service that is used if the user does not choose another one.
   */
  public static AiService getDefaultService()
  {
    AiService service = AiService.fromId(Settings.getInstance().getProperty(PROP_DEFAULT_SERVICE, AiService.ANTHROPIC.getId()));
    return service == null ? AiService.ANTHROPIC : service;
  }

  public static void setDefaultService(AiService service)
  {
    Settings.getInstance().setProperty(PROP_DEFAULT_SERVICE, service.getId());
  }

  /**
   * Returns the API key of the service.
   *
   * @return the key, or an empty string if there is none
   */
  public static String getKey(AiService service)
  {
    return decodeKey(Settings.getInstance().getProperty(property(service, "key"), ""));
  }

  /**
   * Saves the API key. A blank key removes the stored key.
   */
  public static void setKey(AiService service, String key)
  {
    String encoded = encodeKey(key);
    if (encoded.isEmpty())
    {
      Settings.getInstance().removeProperty(property(service, "key"));
    }
    else
    {
      Settings.getInstance().setProperty(property(service, "key"), encoded);
    }
  }

  public static boolean hasKey(AiService service)
  {
    if (!service.requiresKey()) return true;
    return !Settings.getInstance().getProperty(property(service, "key"), "").isEmpty();
  }

  /**
   * Returns the model that is used for the service (the default model of the service if none was chosen).
   */
  public static String getModel(AiService service)
  {
    String model = Settings.getInstance().getProperty(property(service, "model"), "");
    return StringUtil.isBlank(model) ? service.getDefaultModel() : model.trim();
  }

  public static void setModel(AiService service, String model)
  {
    if (StringUtil.isBlank(model) || model.trim().equals(service.getDefaultModel()))
    {
      Settings.getInstance().removeProperty(property(service, "model"));
    }
    else
    {
      Settings.getInstance().setProperty(property(service, "model"), model.trim());
    }
  }

  /**
   * The address of the service. This can be changed with the property <tt>workbench.ai.&lt;service&gt;.url</tt>
   * in the configuration file, e.g. to use a proxy of the company.
   */
  public static String getBaseUrl(AiService service)
  {
    String url = Settings.getInstance().getProperty(property(service, "url"), "");
    return StringUtil.isBlank(url) ? service.getDefaultBaseUrl() : url.trim();
  }

  /**
   * Saves the address of the service. A blank value (or the standard address) removes the stored address.
   */
  public static void setBaseUrl(AiService service, String url)
  {
    if (StringUtil.isBlank(url) || url.trim().equals(service.getDefaultBaseUrl()))
    {
      Settings.getInstance().removeProperty(property(service, "url"));
    }
    else
    {
      Settings.getInstance().setProperty(property(service, "url"), url.trim());
    }
  }

  /**
   * Checks if the assistant can be used without the user doing anything else: at least one service has a key,
   * or the chat in the browser (which needs no key) is the service the user chose as the default.
   */
  public static boolean hasAnyKey()
  {
    for (AiService service : AiService.values())
    {
      if (service.requiresKey() && hasKey(service)) return true;
    }
    return !getDefaultService().requiresKey();
  }

  /**
   * If true, the structure of the database is read in the background as soon as the connection is made,
   * so that the assistant does not have to wait for it. This uses an own connection of the assistant.
   */
  public static boolean isPreloadEnabled()
  {
    return Settings.getInstance().getBoolProperty(PROP_PRELOAD, true);
  }

  public static void setPreloadEnabled(boolean flag)
  {
    Settings.getInstance().setProperty(PROP_PRELOAD, flag);
  }

  /**
   * How long to wait for the answer of the service.
   */
  public static Duration getTimeout()
  {
    int seconds = Settings.getInstance().getIntProperty(PROP_TIMEOUT, DEFAULT_TIMEOUT_SECONDS);
    seconds = Math.max(MIN_TIMEOUT_SECONDS, Math.min(MAX_TIMEOUT_SECONDS, seconds));
    return Duration.ofSeconds(seconds);
  }

  /**
   * Protects a key the same way the passwords of the connection profiles are protected.
   */
  static String encodeKey(String key)
  {
    if (StringUtil.isBlank(key)) return "";

    String trimmed = key.trim();
    if (Settings.getInstance().getUseMasterPassword())
    {
      return ConnectionProfile.MASTER_CRYPT_PREFIX + GlobalPasswordManager.getInstance().encrypt(trimmed);
    }
    return ConnectionProfile.CRYPT_PREFIX + WbDesCipher.getInstance().encryptString(trimmed);
  }

  static String decodeKey(String stored)
  {
    if (StringUtil.isBlank(stored)) return "";

    if (stored.startsWith(ConnectionProfile.CRYPT_PREFIX))
    {
      return WbDesCipher.getInstance().decryptString(stored.substring(ConnectionProfile.CRYPT_PREFIX.length()));
    }
    if (stored.startsWith(ConnectionProfile.MASTER_CRYPT_PREFIX))
    {
      return GlobalPasswordManager.getInstance().decrypt(stored.substring(ConnectionProfile.MASTER_CRYPT_PREFIX.length()));
    }
    // the key was written into the configuration file by hand
    return stored.trim();
  }
}
