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
package workbench.gui.ai;

import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.URI;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import workbench.log.CallerInfo;
import workbench.log.LogMgr;
import workbench.resource.ResourceMgr;

import workbench.ai.WebChatProvider;

import workbench.util.StringUtil;

/**
 * Guides the user through the chat in the browser: the text for the AI is copied to the clipboard, the chat is
 * opened, and the answer of the AI is pasted into this window.
 * <br/>
 * The program itself does not send anything to the chat, the user does that by pasting the text.
 *
 * @see WebChatProvider
 */
public class WebChatDialog
  extends JDialog
{
  private static final int MAX_ANSWER_LENGTH = 1_000_000;

  private final WebChatProvider.Request request;
  private final JTextArea answerArea = new JTextArea(14, 70);
  private final JLabel status = new JLabel(" ");
  private final JButton useButton = new JButton(ResourceMgr.getString("LblAiWebChatUse"));
  private String answer;

  private WebChatDialog(Window owner, WebChatProvider.Request request)
  {
    super(owner, title(request), ModalityType.APPLICATION_MODAL);
    this.request = request;
    setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);

    JPanel content = new JPanel(new BorderLayout(0, 8));
    content.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

    String stepInfo = "";
    if (request.steps() > 1)
    {
      // a large schema needs two requests: say what the chat has to answer in this one, so that the user does not
      // ask the final question in the chat when only the names of the tables are wanted
      stepInfo = ResourceMgr.getString(request.step() == 1 ? "MsgAiWebChatStep1" : "MsgAiWebChatStep2") + "\n\n";
    }
    JTextArea steps = new JTextArea(stepInfo + ResourceMgr.getFormattedString("MsgAiWebChatSteps", request.chatUrl()));
    steps.setEditable(false);
    steps.setLineWrap(true);
    steps.setWrapStyleWord(true);
    steps.setOpaque(false);
    steps.setFocusable(false);
    steps.setBorder(null);

    JButton copyAgain = new JButton(ResourceMgr.getString("LblAiWebChatCopyAgain"));
    copyAgain.addActionListener(e -> copyPrompt());
    JButton openAgain = new JButton(ResourceMgr.getString("LblAiWebChatOpenAgain"));
    openAgain.addActionListener(e -> openChat());
    JPanel stepButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    stepButtons.add(copyAgain);
    stepButtons.add(openAgain);

    JPanel top = new JPanel(new BorderLayout(0, 8));
    top.add(steps, BorderLayout.NORTH);
    top.add(stepButtons, BorderLayout.CENTER);
    top.add(new JLabel(ResourceMgr.getString("LblAiWebChatAnswer")), BorderLayout.SOUTH);
    content.add(top, BorderLayout.NORTH);

    answerArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, answerArea.getFont().getSize()));
    answerArea.setLineWrap(true);
    answerArea.setWrapStyleWord(true);
    answerArea.setMargin(new java.awt.Insets(4, 6, 4, 6));
    content.add(new JScrollPane(answerArea), BorderLayout.CENTER);

    JButton paste = new JButton(ResourceMgr.getString("LblAiWebChatPaste"));
    paste.addActionListener(e -> pasteFromClipboard(false));
    JButton cancel = new JButton(ResourceMgr.getString("LblCancelPlain"));
    cancel.addActionListener(e -> cancelDialog());
    useButton.addActionListener(e -> useAnswer());
    useButton.setEnabled(false);

    JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    left.add(paste);
    JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    right.add(useButton);
    right.add(cancel);
    JPanel buttons = new JPanel(new BorderLayout());
    buttons.add(left, BorderLayout.WEST);
    buttons.add(right, BorderLayout.EAST);

    JPanel bottom = new JPanel(new BorderLayout(0, 6));
    bottom.add(status, BorderLayout.NORTH);
    bottom.add(buttons, BorderLayout.SOUTH);
    content.add(bottom, BorderLayout.SOUTH);

    setContentPane(content);
    getRootPane().setDefaultButton(useButton);

    answerArea.getDocument().addDocumentListener(new DocumentListener()
    {
      @Override
      public void insertUpdate(DocumentEvent e)
      {
        updateButton();
      }

      @Override
      public void removeUpdate(DocumentEvent e)
      {
        updateButton();
      }

      @Override
      public void changedUpdate(DocumentEvent e)
      {
        updateButton();
      }
    });

    JComponent root = getRootPane();
    root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
    root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "use");
    root.getActionMap().put("cancel", new AbstractAction()
    {
      @Override
      public void actionPerformed(ActionEvent e)
      {
        cancelDialog();
      }
    });
    root.getActionMap().put("use", new AbstractAction()
    {
      @Override
      public void actionPerformed(ActionEvent e)
      {
        useAnswer();
      }
    });

    addWindowListener(new WindowAdapter()
    {
      @Override
      public void windowClosing(WindowEvent e)
      {
        cancelDialog();
      }

      // The user comes back from the browser: if the answer was copied, it is taken from the clipboard
      @Override
      public void windowGainedFocus(WindowEvent e)
      {
        if (answerArea.getText().isEmpty()) pasteFromClipboard(true);
      }
    });

    pack();
    setMinimumSize(new Dimension(520, 380));
    setLocationRelativeTo(owner);
  }

  private static String title(WebChatProvider.Request request)
  {
    if (request.steps() > 1)
    {
      return ResourceMgr.getFormattedString("TxtAiWebChatTitleStep", request.step(), request.steps());
    }
    return ResourceMgr.getString("TxtAiWebChatTitle");
  }

  private void updateButton()
  {
    useButton.setEnabled(StringUtil.isNotBlank(answerArea.getText()));
  }

  private void setStatus(String text)
  {
    status.setText(text == null || text.isEmpty() ? " " : text);
  }

  private String clipboardText()
  {
    try
    {
      var clipboard = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard();
      if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor))
      {
        return (String)clipboard.getData(DataFlavor.stringFlavor);
      }
    }
    catch (Exception | LinkageError ex)
    {
      // the clipboard is in use by another program or contains something else
      LogMgr.logDebug(new CallerInfo(){}, "Could not read the clipboard", ex);
    }
    return null;
  }

  private void copyPrompt()
  {
    try
    {
      java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(request.toChatText()), null);
      setStatus(ResourceMgr.getString("MsgAiWebChatCopied"));
    }
    catch (Exception ex)
    {
      LogMgr.logWarning(new CallerInfo(){}, "Could not copy the text to the clipboard", ex);
      setStatus(ResourceMgr.getString("ErrAiWebChatClipboard"));
    }
  }

  private void openChat()
  {
    String url = request.chatUrl();
    try
    {
      if (StringUtil.isBlank(url) || !Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))
      {
        throw new UnsupportedOperationException("The browser can not be opened");
      }
      URI uri = new URI(url.trim());
      // only web pages are opened, never other kinds of addresses (files, programs...)
      String scheme = uri.getScheme();
      if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))
      {
        throw new IllegalArgumentException("Only http and https addresses are opened: " + url);
      }
      Desktop.getDesktop().browse(uri);
    }
    catch (Exception ex)
    {
      LogMgr.logWarning(new CallerInfo(){}, "Could not open the browser for " + url, ex);
      setStatus(ResourceMgr.getFormattedString("ErrAiWebChatBrowser", url));
    }
  }

  /**
   * @param automatic  true if the window got the focus again, in that case the text is only taken if it looks like
   *                   an answer (it is not the text that this window put into the clipboard itself)
   */
  private void pasteFromClipboard(boolean automatic)
  {
    String text = clipboardText();
    if (StringUtil.isBlank(text)) return;
    if (automatic && (text.equals(request.toChatText()) || text.length() > MAX_ANSWER_LENGTH)) return;

    answerArea.setText(text.length() > MAX_ANSWER_LENGTH ? text.substring(0, MAX_ANSWER_LENGTH) : text);
    answerArea.setCaretPosition(0);
    setStatus(ResourceMgr.getString("MsgAiWebChatPasted"));
  }

  private void useAnswer()
  {
    String text = answerArea.getText();
    if (StringUtil.isBlank(text)) return;
    answer = text;
    dispose();
  }

  private void cancelDialog()
  {
    answer = null;
    dispose();
  }

  /**
   * Copies the text, opens the chat and waits for the answer.
   * <br/>
   * This must be called in the event dispatching thread.
   *
   * @return the answer that was pasted by the user, null if the user cancelled
   */
  public static String ask(Window owner, WebChatProvider.Request request)
  {
    WebChatDialog dialog = new WebChatDialog(owner, request);
    dialog.copyPrompt();
    dialog.openChat();
    dialog.setVisible(true);
    return dialog.answer;
  }
}
