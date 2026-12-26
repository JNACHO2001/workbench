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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import workbench.ai.AiException;
import workbench.ai.AiMessages;
import workbench.ai.AiProvider;
import workbench.ai.AiProviders;
import workbench.ai.AiService;
import workbench.ai.AiSettings;
import workbench.ai.JdkHttpTransport;
import workbench.interfaces.Disposable;
import workbench.interfaces.Restoreable;
import workbench.resource.ResourceMgr;

import workbench.gui.components.WbScrollPane;

import workbench.util.HtmlUtil;
import workbench.util.WbThread;

/**
 * The page of the options dialog for the AI assistant: the service that is used by default and,
 * for each service, the API key and the model.
 */
public class AiOptionsPanel
  extends JPanel
  implements Restoreable, Disposable
{
  private static final Color OK_COLOR = new Color(0x15, 0x80, 0x3d);
  private static final Color ERROR_COLOR = new Color(0xdc, 0x26, 0x26);

  // the chats that can be chosen in the list (any other address can be typed)
  private static final String[] CHAT_ADDRESSES =
  {
    "https://claude.ai/new",
    "https://chatgpt.com/",
    "https://gemini.google.com/app",
    "https://chat.deepseek.com/"
  };

  private final JComboBox<AiService> defaultService = new JComboBox<>(AiService.values());
  private final JCheckBox preload = new JCheckBox(ResourceMgr.getString("LblAiPreload"));
  private final List<ServiceRow> rows = new ArrayList<>();

  public AiOptionsPanel()
  {
    super(new BorderLayout());

    JPanel content = new ContentPanel();
    content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

    JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    JLabel serviceLabel = new JLabel(ResourceMgr.getString("LblAiDefaultService"));
    serviceLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 3));
    top.add(serviceLabel);
    top.add(defaultService);
    top.setAlignmentX(LEFT_ALIGNMENT);
    top.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
    content.add(top);

    preload.setToolTipText(ResourceMgr.getDescription("LblAiPreload"));
    preload.setAlignmentX(LEFT_ALIGNMENT);
    preload.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
    content.add(preload);

    for (AiService service : AiService.values())
    {
      ServiceRow row = new ServiceRow(service);
      rows.add(row);
      row.panel.setAlignmentX(LEFT_ALIGNMENT);
      content.add(row.panel);
      content.add(Box.createVerticalStrut(6));
    }

    JTextArea note = new WrappingText(ResourceMgr.getString("LblAiPrivacyNote"));
    note.setAlignmentX(LEFT_ALIGNMENT);
    note.setBorder(BorderFactory.createEmptyBorder(4, 2, 0, 2));
    content.add(note);

    WbScrollPane scroll = new WbScrollPane(content);
    scroll.setBorder(null);
    scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    add(scroll, BorderLayout.CENTER);
  }

  @Override
  public void restoreSettings()
  {
    defaultService.setSelectedItem(AiSettings.getDefaultService());
    preload.setSelected(AiSettings.isPreloadEnabled());
    for (ServiceRow row : rows)
    {
      row.restore();
    }
  }

  @Override
  public void saveSettings()
  {
    AiService selected = (AiService)defaultService.getSelectedItem();
    if (selected != null)
    {
      AiSettings.setDefaultService(selected);
    }
    AiSettings.setPreloadEnabled(preload.isSelected());
    for (ServiceRow row : rows)
    {
      row.save();
    }
  }

  @Override
  public void dispose()
  {
    for (ServiceRow row : rows)
    {
      row.cancelRunningRequest();
    }
  }

  /**
   * The content of the page. It always has the width of the visible area, so that no horizontal scrollbar is needed.
   */
  private static class ContentPanel
    extends JPanel
    implements Scrollable
  {
    @Override
    public Dimension getPreferredScrollableViewportSize()
    {
      return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction)
    {
      return 16;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction)
    {
      return Math.max(16, visibleRect.height - 16);
    }

    @Override
    public boolean getScrollableTracksViewportWidth()
    {
      return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight()
    {
      return false;
    }
  }

  /**
   * A text that breaks the lines at the width of the page, and looks like a label.
   */
  private static class WrappingText
    extends JTextArea
  {
    WrappingText(String text)
    {
      super(text);
      setLineWrap(true);
      setWrapStyleWord(true);
      setEditable(false);
      setOpaque(false);
      setFocusable(false);
      setFont(UIManager.getFont("Label.font"));
      setForeground(UIManager.getColor("Label.foreground"));
    }

    @Override
    public Dimension getPreferredSize()
    {
      // the height depends on the width that is available
      Container parent = getParent();
      int width = parent != null && parent.getWidth() > 0 ? parent.getWidth() : 400;
      setSize(width, Short.MAX_VALUE);
      return new Dimension(width, super.getPreferredSize().height);
    }

    @Override
    public Dimension getMaximumSize()
    {
      return new Dimension(Short.MAX_VALUE, getPreferredSize().height);
    }
  }

  /**
   * The key, the model and the buttons of one service.
   */
  private static class ServiceRow
  {
    private final AiService service;
    private final JPanel panel = new JPanel(new GridBagLayout());
    private final JPasswordField keyField = new JPasswordField(36);
    private final JComboBox<String> addressBox = new JComboBox<>(CHAT_ADDRESSES);
    private final JComboBox<String> modelBox = new JComboBox<>();
    private final JButton loadButton = new JButton(ResourceMgr.getString("LblAiLoadModels"));
    private final JButton testButton = new JButton(ResourceMgr.getString("LblAiTestConnection"));
    private final JTextArea status = new JTextArea(2, 20);
    private volatile Thread worker;

    ServiceRow(AiService service)
    {
      this.service = service;
      panel.setBorder(BorderFactory.createTitledBorder(service.getDisplayName()));
      if (!service.isApi())
      {
        buildChatRow();
        return;
      }

      modelBox.setEditable(true);
      status.setLineWrap(true);
      status.setWrapStyleWord(true);
      status.setEditable(false);
      status.setOpaque(false);
      status.setFocusable(false);
      status.setBorder(null);
      loadButton.setToolTipText(ResourceMgr.getDescription("LblAiLoadModels"));
      testButton.setToolTipText(ResourceMgr.getDescription("LblAiTestConnection"));

      GridBagConstraints c = new GridBagConstraints();
      c.insets = new Insets(3, 6, 3, 6);
      c.anchor = GridBagConstraints.WEST;

      c.gridx = 0;
      c.gridy = 0;
      panel.add(new JLabel(ResourceMgr.getString("LblAiApiKey")), c);
      c.gridx = 1;
      c.gridwidth = 2;
      c.weightx = 1.0;
      c.fill = GridBagConstraints.HORIZONTAL;
      panel.add(keyField, c);

      c.gridx = 0;
      c.gridy = 1;
      c.gridwidth = 1;
      c.weightx = 0;
      c.fill = GridBagConstraints.NONE;
      panel.add(new JLabel(ResourceMgr.getString("LblAiModel")), c);
      c.gridx = 1;
      c.weightx = 1.0;
      c.fill = GridBagConstraints.HORIZONTAL;
      panel.add(modelBox, c);
      c.gridx = 2;
      c.weightx = 0;
      c.fill = GridBagConstraints.NONE;
      panel.add(loadButton, c);

      c.gridx = 0;
      c.gridy = 2;
      c.gridwidth = 1;
      panel.add(testButton, c);
      c.gridx = 1;
      c.gridwidth = 2;
      c.weightx = 1.0;
      c.fill = GridBagConstraints.HORIZONTAL;
      panel.add(status, c);

      loadButton.addActionListener(e -> loadModels());
      testButton.addActionListener(e -> testConnection());
    }

    /**
     * The chat in the browser has no key and no model, only the address of the chat that is opened.
     */
    private void buildChatRow()
    {
      addressBox.setEditable(true);
      addressBox.setToolTipText(ResourceMgr.getDescription("LblAiWebChatAddress"));

      JTextArea info = new WrappingText(ResourceMgr.getString("MsgAiWebChatOptionsInfo"));
      info.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));

      GridBagConstraints c = new GridBagConstraints();
      c.insets = new Insets(3, 6, 3, 6);
      c.anchor = GridBagConstraints.WEST;

      c.gridx = 0;
      c.gridy = 0;
      c.gridwidth = 2;
      c.weightx = 1.0;
      c.fill = GridBagConstraints.HORIZONTAL;
      panel.add(info, c);

      c.gridy = 1;
      c.gridwidth = 1;
      c.weightx = 0;
      c.fill = GridBagConstraints.NONE;
      panel.add(new JLabel(ResourceMgr.getString("LblAiWebChatAddress")), c);
      c.gridx = 1;
      c.weightx = 1.0;
      c.fill = GridBagConstraints.HORIZONTAL;
      panel.add(addressBox, c);
    }

    void restore()
    {
      if (!service.isApi())
      {
        addressBox.setSelectedItem(AiSettings.getBaseUrl(service));
        return;
      }
      keyField.setText(AiSettings.getKey(service));
      modelBox.setModel(new DefaultComboBoxModel<>(new String[] { AiSettings.getModel(service) }));
      modelBox.setSelectedItem(AiSettings.getModel(service));
    }

    void save()
    {
      if (!service.isApi())
      {
        Object address = addressBox.getEditor().getItem();
        AiSettings.setBaseUrl(service, address == null ? "" : address.toString());
        return;
      }
      AiSettings.setKey(service, new String(keyField.getPassword()));
      AiSettings.setModel(service, getModelName());
    }

    private String getModelName()
    {
      Object item = modelBox.getEditor().getItem();
      return item == null ? "" : item.toString().trim();
    }

    /**
     * Uses the values that are currently in the fields, they do not have to be saved to try them.
     */
    private AiProvider createProvider()
    {
      return AiProviders.create(service, new String(keyField.getPassword()), getModelName(), AiSettings.getBaseUrl(service),
                                new JdkHttpTransport(), AiSettings.getTimeout());
    }

    void cancelRunningRequest()
    {
      Thread t = worker;
      if (t != null) t.interrupt();
    }

    private void setBusy(boolean busy, String message)
    {
      loadButton.setEnabled(!busy);
      testButton.setEnabled(!busy);
      showStatus(message, null);
    }

    private void showStatus(String message, Color color)
    {
      status.setForeground(color == null ? UIManager.getColor("Label.foreground") : color);
      status.setText(message.trim());
      status.setCaretPosition(0);
      // the text can be longer than the space that is available
      status.setToolTipText(message.trim().isEmpty() ? null : "<html>" + HtmlUtil.escapeHTML(message).replace("\n", "<br>") + "</html>");
    }

    private void testConnection()
    {
      final AiProvider provider = createProvider();
      setBusy(true, ResourceMgr.getString("MsgAiTesting"));

      Thread t = new WbThread("AI test " + service.getId())
      {
        @Override
        public void run()
        {
          boolean ok = false;
          String message;
          try
          {
            provider.ping();
            ok = true;
            message = ResourceMgr.getFormattedString("MsgAiTestOk", provider.getModel());
          }
          catch (AiException ex)
          {
            message = AiMessages.describe(ex, provider.getModel());
          }
          final boolean success = ok;
          final String text = message;
          SwingUtilities.invokeLater(() ->
          {
            worker = null;
            setBusy(false, " ");
            showStatus(text, success ? OK_COLOR : ERROR_COLOR);
          });
        }
      };
      worker = t;
      t.start();
    }

    private void loadModels()
    {
      final AiProvider provider = createProvider();
      final String current = getModelName();
      setBusy(true, ResourceMgr.getString("MsgAiLoadingModels"));

      Thread t = new WbThread("AI models " + service.getId())
      {
        @Override
        public void run()
        {
          List<String> models = null;
          String error = null;
          try
          {
            models = provider.listModels();
          }
          catch (AiException ex)
          {
            error = AiMessages.describe(ex, provider.getModel());
          }
          final List<String> found = models;
          final String problem = error;
          SwingUtilities.invokeLater(() ->
          {
            worker = null;
            setBusy(false, " ");
            if (found == null)
            {
              showStatus(problem, ERROR_COLOR);
              return;
            }
            DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>(found.toArray(new String[0]));
            modelBox.setModel(model);
            modelBox.setSelectedItem(current);
            showStatus(ResourceMgr.getFormattedString("MsgAiModelsLoaded", found.size()), OK_COLOR);
          });
        }
      };
      worker = t;
      t.start();
    }
  }
}
