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

import java.util.List;

import workbench.util.StringUtil;

/**
 * The "provider" for the chat in the browser: there is no connection to a service.
 * <br/>
 * The text is handed to an {@link AnswerHandler} (a window) that copies it to the clipboard, opens the chat
 * and waits until the user has pasted the answer of the AI. Everything else (extracting the SQL, the checks) is the
 * same as with the services that have an API.
 * <br/>
 * Nothing is sent by the program itself: the user sends the text to the chat, and so decides what leaves the computer.
 */
public class WebChatProvider
  implements AiProvider
{
  /**
   * What the user has to be asked for.
   *
   * @param prompt   the text that has to be pasted into the chat
   * @param chatUrl  the address of the chat that should be opened
   * @param step     the number of this request, 0 if there is only one
   * @param steps    the number of requests that are needed for the question (a large schema needs two)
   */
  public record Request(AiPrompt prompt, String chatUrl, int step, int steps)
  {
    /**
     * The text that is copied to the clipboard and pasted into the chat.
     */
    public String toChatText()
    {
      return buildChatText(prompt, step, steps);
    }
  }

  /**
   * Shows the text to the user and returns the answer that the user pasted.
   */
  public interface AnswerHandler
  {
    /**
     * This is called in the thread that waits for the answer, not in the event dispatching thread.
     *
     * @return the answer of the AI
     * @throws AiException with the kind CANCELLED if the user does not want to continue
     */
    String ask(Request request)
      throws AiException;
  }

  /**
   * Creates the text that is pasted into the chat.
   * <br/>
   * A chat has no idea what the text is for, and often treats a long text as an attached file. So the text
   * starts and ends with a short note that says in which step the request is and what the answer has to look like.
   * Without this, a chat answers the question of the first step (which only asks for the names of the tables)
   * as if it were the final one.
   *
   * @param prompt  the text of the request
   * @param step    the number of this request, 0 if there is only one
   * @param steps   the number of requests (2 for a large schema)
   */
  static String buildChatText(AiPrompt prompt, int step, int steps)
  {
    String intro;
    String reminder;
    if (steps > 1 && step == 1)
    {
      intro = "[SQL Workbench/J - step 1 of 2] This is step 1 of 2 of an automated request from a SQL tool. " +
              "Do NOT answer the final question yet. Only do the task that is described below: choose the tables " +
              "that are needed and reply with their names. The tool will send you step 2 afterwards.";
      reminder = "REMINDER (step 1 of 2): reply now ONLY with the names of the tables, one per line, " +
                 "or with the single word NONE. No explanations, no SQL.";
    }
    else if (steps > 1)
    {
      intro = "[SQL Workbench/J - step 2 of 2] This is step 2 of 2 of the request. The tables below were chosen in step 1. " +
              "Now write the SQL for the request that is at the end of this text.";
      reminder = "REMINDER (step 2 of 2): reply now ONLY with the SQL, inside one ```sql code block. " +
                 "No text outside the code block.";
    }
    else
    {
      intro = "[SQL Workbench/J] This text is a request from a SQL tool. Follow the instructions below exactly " +
              "and reply only in the format they ask for.";
      reminder = "REMINDER: reply now ONLY with the SQL, inside one ```sql code block. No text outside the code block.";
    }
    return intro + "\n\n" + prompt.toChatText() + "\n\n----------------------------------------\n\n" + reminder + "\n";
  }

  private final String chatUrl;
  private volatile AnswerHandler handler;
  private volatile int step;
  private volatile int steps;

  public WebChatProvider(String chatUrl)
  {
    this.chatUrl = chatUrl;
  }

  public void setAnswerHandler(AnswerHandler handler)
  {
    this.handler = handler;
  }

  /**
   * Tells the user that this request is one of several (e.g. "step 1 of 2").
   */
  public void setStep(int step, int steps)
  {
    this.step = step;
    this.steps = steps;
  }

  public String getChatUrl()
  {
    return chatUrl;
  }

  @Override
  public AiService getService()
  {
    return AiService.WEB_CHAT;
  }

  @Override
  public String getModel()
  {
    return "";
  }

  @Override
  public String complete(AiPrompt prompt)
    throws AiException
  {
    AnswerHandler h = handler;
    if (h == null)
    {
      throw new AiException(AiException.Kind.OTHER, "There is no window to ask for the answer of the chat");
    }
    if (Thread.currentThread().isInterrupted())
    {
      throw new AiException(AiException.Kind.CANCELLED, "");
    }

    String answer = h.ask(new Request(prompt, chatUrl, step, steps));
    if (StringUtil.isBlank(answer))
    {
      throw new AiException(AiException.Kind.BAD_RESPONSE, "");
    }
    return answer;
  }

  /**
   * There is no list of models, the model is chosen in the chat.
   */
  @Override
  public List<String> listModels()
  {
    return List.of();
  }

  /**
   * There is nothing to check, so nothing is shown to the user.
   */
  @Override
  public String ping()
  {
    return "OK";
  }
}
