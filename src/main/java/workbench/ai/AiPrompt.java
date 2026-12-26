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

/**
 * The text that is sent to the AI: the rules (system message) and the actual question (user message).
 * <br/>
 * This is everything that leaves the computer. {@link #toPreviewText()} shows it to the user.
 */
public class AiPrompt
{
  private final String system;
  private final String user;

  public AiPrompt(String system, String user)
  {
    this.system = system;
    this.user = user;
  }

  public String getSystem()
  {
    return system;
  }

  public String getUser()
  {
    return user;
  }

  /**
   * The complete text, as it should be shown to the user before it is sent.
   */
  public String toPreviewText()
  {
    return system + "\n\n----------------------------------------\n\n" + user;
  }

  /**
   * The text for a chat in the browser, where the rules and the question are pasted together.
   */
  public String toChatText()
  {
    return system + "\n\n----------------------------------------\n\n" + user;
  }

  /**
   * The size of the text that is sent, in characters.
   */
  public int length()
  {
    return system.length() + user.length();
  }
}
