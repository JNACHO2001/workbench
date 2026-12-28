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
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.DefaultListSelectionModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import workbench.ai.AiException;
import workbench.ai.AiMessages;
import workbench.ai.AiPrompt;
import workbench.ai.AiProvider;
import workbench.ai.AiProviders;
import workbench.ai.AiService;
import workbench.ai.AiSettings;
import workbench.ai.AssistantSession;
import workbench.ai.GeneratedSql;
import workbench.ai.SchemaTarget;
import workbench.ai.SqlAssistant;
import workbench.ai.WebChatProvider;
import workbench.log.CallerInfo;
import workbench.log.LogMgr;
import workbench.resource.ResourceMgr;
import workbench.resource.Settings;

import workbench.gui.WbSwingUtilities;
import workbench.gui.actions.EscAction;

import workbench.util.ExceptionUtil;
import workbench.util.StringUtil;
import workbench.util.WbThread;

/**
 * The small window of the AI assistant: the user writes what is needed, the AI writes the SQL.
 * <br/>
 * The window only produces an {@link Outcome}, putting the SQL into the editor is done by the caller.
 * Nothing is ever run on the database.
 *
 * @see SqlAssistant
 */
public class AiAssistantDialog
  extends JDialog
{
  /**
   * What the user got from the window.
   */
  public static class Outcome
  {
    private final GeneratedSql sql;
    private final String request;
    private final boolean replaceSelection;
    private final boolean openSettings;

    private Outcome(GeneratedSql sql, String request, boolean replaceSelection, boolean openSettings)
    {
      this.sql = sql;
      this.request = request;
      this.replaceSelection = replaceSelection;
      this.openSettings = openSettings;
    }

    /**
     * The SQL that was written by the AI (null if the user wants to open the settings).
     */
    public GeneratedSql getSql()
    {
      return sql;
    }

    /**
     * What the user asked for.
     */
    public String getRequest()
    {
      return request;
    }

    /**
     * True if the SQL that was selected in the editor was used as the starting point,
     * so the new SQL replaces it.
     */
    public boolean isReplaceSelection()
    {
      return replaceSelection;
    }

    /**
     * True if the service has no key and the user wants to enter it in the settings.
     */
    public boolean isOpenSettings()
    {
      return openSettings;
    }
  }

  private static final String SETTINGS_ID = "workbench.gui.ai.assistantdialog";
  private static AiService lastService;

  private enum Job
  {
    GENERATE,
    PREVIEW,
    LIST_TABLES
  }

  private final AssistantSession session;
  private final String selectedSql;
  private final Set<String> chosenTables = new LinkedHashSet<>();
  private boolean updatingTargets;

  private JTextArea requestField;
  private JComboBox<AiService> serviceCombo;
  private JComboBox<SchemaTarget> schemaCombo;
  private JButton chooseTablesButton;
  private JCheckBox useSelectionBox;
  private JTextArea statusArea;
  private JButton previewButton;
  private JButton refreshButton;
  private JButton generateButton;
  private JButton closeButton;

  private Task currentTask;
  private Outcome outcome;
  private String progressText;
  private long progressStart;
  private final javax.swing.Timer ticker = new javax.swing.Timer(1000, e -> tick());

  /**
   * @param owner           the window that owns this dialog
   * @param session         the session of the assistant, with its own connection to the database
   * @param selectedSql     the SQL that is selected in the editor, may be null
   * @param initialRequest  text for the request (e.g. what was written before), may be null
   */
  public AiAssistantDialog(Frame owner, AssistantSession session, String selectedSql, String initialRequest)
  {
    super(owner, ResourceMgr.getString("TxtAiAssistantTitle"), true);
    this.session = session;
    this.selectedSql = StringUtil.isBlank(selectedSql) ? null : selectedSql;
    initComponents();
    if (initialRequest != null) requestField.setText(initialRequest);

    if (!Settings.getInstance().restoreWindowSize(this, SETTINGS_ID))
    {
      setSize(700, 430);
    }
    setMinimumSize(new Dimension(620, 380));
    WbSwingUtilities.center(this, owner);
    loadSchemas();
  }

  /**
   * Shows the window and waits until it is closed.
   *
   * @return what the user got, or null if the window was closed without a result
   */
  public Outcome showDialog()
  {
    setVisible(true);
    return outcome;
  }

  private void initComponents()
  {
    setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
    addWindowListener(new WindowAdapter()
    {
      @Override
      public void windowClosing(WindowEvent e)
      {
        closeDialog();
      }

      @Override
      public void windowOpened(WindowEvent e)
      {
        requestField.requestFocusInWindow();
      }
    });
    new EscAction(this, e -> closeDialog());

    JPanel content = new JPanel(new GridBagLayout());
    content.setBorder(BorderFactory.createEmptyBorder(12, 12, 10, 12));
    getContentPane().add(content, BorderLayout.CENTER);

    GridBagConstraints gbc = new GridBagConstraints();
    gbc.gridx = 0;
    gbc.gridy = 0;
    gbc.gridwidth = GridBagConstraints.REMAINDER;
    gbc.anchor = GridBagConstraints.WEST;
    gbc.fill = GridBagConstraints.HORIZONTAL;
    gbc.weightx = 1;

    JLabel title = new JLabel(ResourceMgr.getString("LblAiWhatNeed"));
    title.setFont(title.getFont().deriveFont(Font.BOLD));
    content.add(title, gbc);

    JLabel example = new JLabel(ResourceMgr.getString("MsgAiExample"));
    example.setForeground(UIManager.getColor("Label.disabledForeground"));
    gbc.gridy++;
    gbc.insets = new Insets(2, 0, 6, 0);
    content.add(example, gbc);

    requestField = new JTextArea(5, 40);
    requestField.setLineWrap(true);
    requestField.setWrapStyleWord(true);
    requestField.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, Set.of(KeyStroke.getKeyStroke("TAB")));
    requestField.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, Set.of(KeyStroke.getKeyStroke("shift TAB")));
    requestField.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "generate");
    requestField.getActionMap().put("generate", new AbstractAction()
    {
      @Override
      public void actionPerformed(ActionEvent e)
      {
        onGenerate();
      }
    });
    gbc.gridy++;
    gbc.insets = new Insets(0, 0, 6, 0);
    gbc.fill = GridBagConstraints.BOTH;
    gbc.weighty = 1;
    content.add(new JScrollPane(requestField), gbc);

    gbc.weighty = 0;
    gbc.fill = GridBagConstraints.HORIZONTAL;

    useSelectionBox = new JCheckBox(ResourceMgr.getString("LblAiUseSelection"));
    useSelectionBox.setSelected(selectedSql != null);
    useSelectionBox.setEnabled(selectedSql != null);
    gbc.gridy++;
    content.add(useSelectionBox, gbc);

    // service, schema and tables
    JPanel options = new JPanel(new GridBagLayout());
    GridBagConstraints oc = new GridBagConstraints();
    oc.gridy = 0;
    oc.anchor = GridBagConstraints.WEST;
    oc.insets = new Insets(0, 0, 0, 6);

    serviceCombo = new JComboBox<>(AiService.values());
    serviceCombo.setRenderer(new DefaultListCellRenderer()
    {
      @Override
      public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus)
      {
        super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
        if (value instanceof AiService)
        {
          AiService service = (AiService)value;
          String text = service.getDisplayName();
          if (!AiSettings.hasKey(service)) text += " (" + ResourceMgr.getString("LblAiNoKeyShort") + ")";
          setText(text);
        }
        return this;
      }
    });
    serviceCombo.setSelectedItem(lastService != null ? lastService : AiSettings.getDefaultService());

    // the real schema is known as soon as the own connection of the assistant is open
    schemaCombo = new JComboBox<>(new DefaultComboBoxModel<>(new SchemaTarget[] { SchemaTarget.UNKNOWN }));
    schemaCombo.setRenderer(new DefaultListCellRenderer()
    {
      @Override
      public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus)
      {
        super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
        if (value instanceof SchemaTarget && ((SchemaTarget)value).isEmpty())
        {
          setText("...");
        }
        return this;
      }
    });
    schemaCombo.addActionListener(e ->
    {
      if (updatingTargets) return;
      chosenTables.clear();
      updateChooseTablesButton();
    });

    chooseTablesButton = new JButton();
    chooseTablesButton.setToolTipText(ResourceMgr.getDescription("LblAiChooseTables"));
    chooseTablesButton.addActionListener(e -> onChooseTables());
    updateChooseTablesButton();

    options.add(new JLabel(ResourceMgr.getString("LblAiService")), oc);
    oc.gridx = 1;
    options.add(serviceCombo, oc);
    oc.gridx = 2;
    oc.insets = new Insets(0, 12, 0, 6);
    options.add(new JLabel(ResourceMgr.getString("LblAiSchema")), oc);
    oc.gridx = 3;
    oc.weightx = 1;
    oc.fill = GridBagConstraints.HORIZONTAL;
    oc.insets = new Insets(0, 0, 0, 6);
    options.add(schemaCombo, oc);
    oc.gridx = 4;
    oc.weightx = 0;
    oc.fill = GridBagConstraints.NONE;
    oc.insets = new Insets(0, 0, 0, 0);
    options.add(chooseTablesButton, oc);

    gbc.gridy++;
    gbc.insets = new Insets(6, 0, 6, 0);
    content.add(options, gbc);

    statusArea = new JTextArea(3, 20);
    statusArea.setEditable(false);
    statusArea.setLineWrap(true);
    statusArea.setWrapStyleWord(true);
    statusArea.setOpaque(false);
    statusArea.setBorder(BorderFactory.createEmptyBorder());
    statusArea.setFont(UIManager.getFont("Label.font"));
    JScrollPane statusScroll = new JScrollPane(statusArea);
    statusScroll.setBorder(BorderFactory.createEmptyBorder());
    statusScroll.setViewportBorder(null);
    statusScroll.setOpaque(false);
    statusScroll.getViewport().setOpaque(false);
    gbc.gridy++;
    gbc.insets = new Insets(0, 0, 6, 0);
    content.add(statusScroll, gbc);

    // buttons
    previewButton = new JButton(ResourceMgr.getString("LblAiPreview"));
    previewButton.setToolTipText(ResourceMgr.getDescription("LblAiPreview"));
    previewButton.addActionListener(e -> onPreview());

    refreshButton = new JButton(ResourceMgr.getString("LblAiRefreshSchema"));
    refreshButton.setToolTipText(ResourceMgr.getDescription("LblAiRefreshSchema"));
    refreshButton.addActionListener(e ->
    {
      session.refresh();
      setStatus(ResourceMgr.getString("MsgAiSchemaRefreshed"), false);
    });

    generateButton = new JButton(ResourceMgr.getString("LblAiGenerate"));
    generateButton.setToolTipText("Ctrl+Enter");
    generateButton.addActionListener(e -> onGenerate());
    getRootPane().setDefaultButton(generateButton);

    closeButton = new JButton(ResourceMgr.getString("LblClose"));
    closeButton.addActionListener(e -> closeDialog());

    JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    left.add(previewButton);
    left.add(refreshButton);
    JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    right.add(generateButton);
    right.add(closeButton);
    JPanel buttons = new JPanel(new BorderLayout());
    buttons.add(left, BorderLayout.WEST);
    buttons.add(right, BorderLayout.EAST);
    gbc.gridy++;
    gbc.insets = new Insets(0, 0, 0, 0);
    content.add(buttons, gbc);

    setStatus("", false);
  }

  private void updateChooseTablesButton()
  {
    if (chosenTables.isEmpty())
    {
      chooseTablesButton.setText(ResourceMgr.getString("LblAiChooseTables"));
    }
    else
    {
      chooseTablesButton.setText(ResourceMgr.getFormattedString("LblAiChooseTablesCount", chosenTables.size()));
    }
  }

  private void setStatus(String text, boolean error)
  {
    statusArea.setText(text);
    Color color = error ? UIManager.getColor("Component.error.focusedBorderColor") : UIManager.getColor("Label.foreground");
    if (error && color == null) color = new Color(0xC0392B);
    statusArea.setForeground(color);
  }

  private SchemaTarget getSelectedTarget()
  {
    SchemaTarget target = (SchemaTarget)schemaCombo.getSelectedItem();
    return target == null ? SchemaTarget.UNKNOWN : target;
  }

  /**
   * Reads the list of schemas in the background (with the own connection of the assistant).
   * The preload of the structure was started when the connection was made, so this is usually ready at once.
   */
  private void loadSchemas()
  {
    WbThread thread = new WbThread("AiAssistant schemas")
    {
      @Override
      public void run()
      {
        try
        {
          final List<SchemaTarget> targets = session.getAssistant().listTargets();
          SwingUtilities.invokeLater(() -> fillSchemas(targets));
        }
        catch (Exception ex)
        {
          LogMgr.logWarning(new CallerInfo(){}, "The AI assistant could not read the schemas", ex);
          final String message = ResourceMgr.getFormattedString("ErrAiReadSchema", ExceptionUtil.getDisplay(ex));
          SwingUtilities.invokeLater(() ->
          {
            if (currentTask == null && isDisplayable()) setStatus(message, true);
          });
        }
      }
    };
    thread.start();
  }

  private void fillSchemas(List<SchemaTarget> targets)
  {
    if (!isDisplayable() || targets.isEmpty()) return;
    SchemaTarget selected = getSelectedTarget();
    if (selected.isEmpty()) selected = targets.get(0); // the first entry is the current schema
    updatingTargets = true;
    try
    {
      schemaCombo.setModel(new DefaultComboBoxModel<>(targets.toArray(new SchemaTarget[0])));
      schemaCombo.setSelectedItem(selected);
    }
    finally
    {
      updatingTargets = false;
    }
  }

  private void onGenerate()
  {
    if (currentTask != null) return;

    String request = requestField.getText().trim();
    if (request.isEmpty())
    {
      setStatus(ResourceMgr.getString("MsgAiNoRequest"), true);
      requestField.requestFocusInWindow();
      return;
    }

    AiService service = (AiService)serviceCombo.getSelectedItem();
    if (!AiSettings.hasKey(service))
    {
      if (WbSwingUtilities.getYesNo(this, ResourceMgr.getFormattedString("MsgAiAskOpenSettings", service.getDisplayName())))
      {
        outcome = new Outcome(null, request, false, true);
        closeWindow();
      }
      return;
    }
    start(Job.GENERATE);
  }

  /**
   * Asks the user to paste the text into a chat in the browser, and to bring the answer back.
   * <br/>
   * This is called in the thread that waits for the answer, the window is shown in the event dispatching thread.
   */
  private String askInBrowser(WebChatProvider.Request request)
    throws AiException
  {
    final String[] answer = new String[1];
    try
    {
      SwingUtilities.invokeAndWait(() -> answer[0] = WebChatDialog.ask(this, request));
    }
    catch (InterruptedException ex)
    {
      Thread.currentThread().interrupt();
      throw new AiException(AiException.Kind.CANCELLED, "");
    }
    catch (InvocationTargetException ex)
    {
      LogMgr.logError(new CallerInfo(){}, "Could not show the window for the chat in the browser", ex.getCause());
      throw new AiException(AiException.Kind.OTHER, String.valueOf(ex.getCause()));
    }

    if (answer[0] == null) throw new AiException(AiException.Kind.CANCELLED, "");
    return answer[0];
  }

  private void onPreview()
  {
    if (currentTask != null) return;
    start(Job.PREVIEW);
  }

  private void onChooseTables()
  {
    if (currentTask != null) return;
    start(Job.LIST_TABLES);
  }

  private void start(Job job)
  {
    AiService service = (AiService)serviceCombo.getSelectedItem();
    String request = requestField.getText().trim();
    boolean useSelection = selectedSql != null && useSelectionBox.isSelected();
    if (job == Job.GENERATE) lastService = service;

    Task task = new Task(job, service, getSelectedTarget(), request, useSelection ? selectedSql : null, new ArrayList<>(chosenTables));
    currentTask = task;
    setBusy(true);
    setProgress(ResourceMgr.getString(job == Job.LIST_TABLES ? "MsgAiLoadingTables" : "MsgAiReadingSchema"));
    task.start();
  }

  /**
   * Shows what is going on. After a few seconds the number of seconds is shown as well,
   * so it is clear that the program is still working.
   */
  private void setProgress(String text)
  {
    progressText = text;
    progressStart = System.currentTimeMillis();
    setStatus(text, false);
  }

  private void tick()
  {
    if (currentTask == null || progressText == null) return;
    long seconds = (System.currentTimeMillis() - progressStart) / 1000;
    if (seconds >= 3)
    {
      setStatus(progressText + "  (" + seconds + " s)", false);
    }
  }

  private void setBusy(boolean busy)
  {
    if (busy)
    {
      if (!ticker.isRunning()) ticker.start();
    }
    else
    {
      ticker.stop();
      progressText = null;
    }
    requestField.setEnabled(!busy);
    serviceCombo.setEnabled(!busy);
    schemaCombo.setEnabled(!busy);
    chooseTablesButton.setEnabled(!busy);
    useSelectionBox.setEnabled(!busy && selectedSql != null);
    previewButton.setEnabled(!busy);
    refreshButton.setEnabled(!busy);
    generateButton.setEnabled(!busy);
    closeButton.setText(ResourceMgr.getString(busy ? "LblCancelPlain" : "LblClose"));
  }

  /**
   * Stops what is running, or closes the window if nothing is running.
   */
  private void closeDialog()
  {
    if (currentTask != null)
    {
      Task task = currentTask;
      currentTask = null;
      task.cancel();
      setBusy(false);
      setStatus(ResourceMgr.getString("ErrAiCancelled"), false);
      return;
    }
    closeWindow();
  }

  private void closeWindow()
  {
    ticker.stop();
    Settings.getInstance().storeWindowSize(this, SETTINGS_ID);
    dispose();
  }

  private void taskFinished(Task task, GeneratedSql result, AiPrompt prompt, List<String> tableNames, String error)
  {
    if (currentTask != task) return; // was cancelled, the window is already free
    currentTask = null;
    setBusy(false);

    if (error != null)
    {
      setStatus(error, true);
      return;
    }
    setStatus("", false);

    switch (task.job)
    {
      case LIST_TABLES:
        chooseTables(tableNames);
        break;
      case PREVIEW:
        showPreview(task.service, prompt, task.firstStep);
        break;
      default:
        useResult(task, result);
        break;
    }
  }

  private void useResult(Task task, GeneratedSql result)
  {
    if (result == null || StringUtil.isBlank(result.getSql()))
    {
      setStatus(ResourceMgr.getString("MsgAiEmptyAnswer"), true);
      return;
    }
    if (!result.hasStatement())
    {
      // the AI could not do it and explains why (in comments)
      StringBuilder message = new StringBuilder(ResourceMgr.getFormattedString("MsgAiNoSql", result.getCommentText()));
      if (task.pickedByAi)
      {
        message.append("\n");
        if (task.picked.isEmpty())
        {
          message.append(ResourceMgr.getString("MsgAiPickedNone"));
        }
        else
        {
          message.append(ResourceMgr.getFormattedString("MsgAiPickedTables", String.join(", ", task.picked)));
        }
      }
      message.append("\n").append(ResourceMgr.getString("MsgAiNoSqlHint"));
      setStatus(message.toString(), true);
      return;
    }
    outcome = new Outcome(result, task.request, task.currentSql != null, false);
    closeWindow();
  }

  private void showPreview(AiService service, AiPrompt prompt, AiPrompt firstStep)
  {
    if (prompt == null) return;
    String content = prompt.toPreviewText();
    int length = prompt.length();
    if (firstStep != null)
    {
      // very large schema: the real text of the second step depends on the tables that the AI chooses
      String line = "========================================\n";
      content = line + ResourceMgr.getString("TxtAiPreviewStep1") + "\n" + line + "\n" + firstStep.toPreviewText() + "\n\n" +
                line + ResourceMgr.getString("TxtAiPreviewStep2") + "\n" + line + "\n" + content;
      length += firstStep.length();
    }
    JTextArea text = new JTextArea(content);
    text.setEditable(false);
    text.setLineWrap(true);
    text.setWrapStyleWord(true);
    text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, text.getFont().getSize()));
    text.setCaretPosition(0);
    JScrollPane scroll = new JScrollPane(text);
    scroll.setPreferredSize(new Dimension(760, 460));

    JTextArea info = new JTextArea(ResourceMgr.getFormattedString("MsgAiPreviewInfo", service.getDisplayName(), length));
    info.setEditable(false);
    info.setLineWrap(true);
    info.setWrapStyleWord(true);
    info.setOpaque(false);
    info.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));

    JPanel panel = new JPanel(new BorderLayout());
    panel.add(info, BorderLayout.NORTH);
    panel.add(scroll, BorderLayout.CENTER);
    JOptionPane.showMessageDialog(this, panel, ResourceMgr.getString("TxtAiPreviewTitle"), JOptionPane.PLAIN_MESSAGE);
  }

  private void chooseTables(List<String> names)
  {
    if (names == null || names.isEmpty()) return;
    TableChooser chooser = new TableChooser(names, chosenTables);
    if (WbSwingUtilities.getOKCancel(ResourceMgr.getString("LblAiChooseTables"), this, chooser))
    {
      chosenTables.clear();
      chosenTables.addAll(chooser.getChosen());
      updateChooseTablesButton();
    }
  }

  /**
   * The work that is done in the background: reading the structure, and asking the AI.
   * <br/>
   * The thread of a job is only interrupted while it waits for the AI. The retrieval of the structure
   * is stopped with a flag, because interrupting a thread that is inside of a JDBC driver is risky.
   */
  private class Task
    extends WbThread
  {
    private final Job job;
    private final AiService service;
    private final SchemaTarget target;
    private final String request;
    private final String currentSql;
    private final List<String> tables;
    private volatile boolean cancelled;
    private volatile boolean waitingForAi;
    private volatile AiPrompt firstStep;
    private volatile boolean pickedByAi;
    private volatile List<String> picked = new ArrayList<>();

    Task(Job job, AiService service, SchemaTarget target, String request, String currentSql, List<String> tables)
    {
      super("AiAssistant " + job);
      this.job = job;
      this.service = service;
      this.target = target;
      this.request = request;
      this.currentSql = currentSql;
      this.tables = tables;
    }

    void cancel()
    {
      cancelled = true;
      SqlAssistant current = session.peekAssistant();
      if (current != null) current.cancel();
      if (waitingForAi)
      {
        interrupt();
      }
      else
      {
        // a driver that does not answer can not be interrupted: if the work is still going on a little
        // later, the own connection of the assistant is closed (the connection of the user is not touched)
        WbThread watcher = new WbThread("AiAssistant abort")
        {
          @Override
          public void run()
          {
            WbThread.sleepSilently(3000);
            if (Task.this.isAlive())
            {
              session.abort();
            }
          }
        };
        watcher.start();
      }
    }

    private void showStatus(String text)
    {
      SwingUtilities.invokeLater(() ->
      {
        if (currentTask == this) setProgress(text);
      });
    }

    @Override
    public void run()
    {
      GeneratedSql result = null;
      AiPrompt prompt = null;
      List<String> names = null;
      String error = null;
      try
      {
        SqlAssistant assistant = session.getAssistant();
        SchemaTarget target = this.target.isEmpty() ? assistant.getCurrentTarget() : this.target;
        if (job == Job.LIST_TABLES)
        {
          names = assistant.listTableNames(target);
        }
        else
        {
          AiProvider provider = job == Job.GENERATE ? AiProviders.create(service) : null;
          WebChatProvider webChat = null;
          if (provider instanceof WebChatProvider wcp)
          {
            webChat = wcp;
            webChat.setAnswerHandler(AiAssistantDialog.this::askInBrowser);
          }
          List<String> detailTables = new ArrayList<>(tables);

          // a very large schema: the AI chooses the tables that are needed (only the names are sent),
          // unless the user already chose them
          if (tables.isEmpty())
          {
            List<String> allNames = assistant.listTableNames(target);
            if (assistant.needsTablePicking(allNames))
            {
              if (job == Job.GENERATE && !cancelled)
              {
                showStatus(ResourceMgr.getFormattedString("MsgAiPicking", allNames.size(), service.getDisplayName()));
                waitingForAi = true;
                if (!cancelled)
                {
                  // with the chat in the browser the user has to do this step by hand as well
                  if (webChat != null) webChat.setStep(1, 2);
                  List<String> chosenByAi = assistant.pickTables(provider, target, allNames, request, currentSql);
                  detailTables.addAll(chosenByAi);
                  picked = chosenByAi;
                  pickedByAi = true;
                }
                waitingForAi = false;
                showStatus(ResourceMgr.getString("MsgAiReadingSchema"));
              }
              else if (job == Job.PREVIEW)
              {
                firstStep = assistant.buildPickPrompt(target, allNames, request, currentSql);
              }
            }
          }

          if (!cancelled)
          {
            prompt = assistant.buildPrompt(target, request, currentSql, detailTables);
            if (prompt == null && !cancelled)
            {
              error = ResourceMgr.getString("ErrAiCancelled");
            }
          }
          if (prompt != null && job == Job.GENERATE && !cancelled)
          {
            String waiting = webChat != null ? ResourceMgr.getString("MsgAiWaitingWebChat") : ResourceMgr.getFormattedString("MsgAiWaiting", service.getDisplayName());
            if (webChat != null) webChat.setStep(pickedByAi ? 2 : 0, pickedByAi ? 2 : 0);
            if (!picked.isEmpty())
            {
              waiting += "\n" + ResourceMgr.getFormattedString("MsgAiPickedTables", String.join(", ", picked));
            }
            showStatus(waiting);
            waitingForAi = true;
            if (!cancelled)
            {
              result = assistant.generate(provider, prompt);
            }
            waitingForAi = false;
          }
        }
      }
      catch (AiException ex)
      {
        waitingForAi = false;
        if (!cancelled)
        {
          error = AiMessages.describe(ex, AiSettings.getModel(service));
        }
      }
      catch (Exception ex)
      {
        waitingForAi = false;
        LogMgr.logError(new CallerInfo(){}, "The AI assistant could not read the schema", ex);
        if (!cancelled)
        {
          error = ResourceMgr.getFormattedString("ErrAiReadSchema", ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        }
      }

      if (cancelled) return; // the window was already released by closeDialog()

      final GeneratedSql finalResult = result;
      final AiPrompt finalPrompt = prompt;
      final List<String> finalNames = names;
      final String finalError = error;
      SwingUtilities.invokeLater(() -> taskFinished(this, finalResult, finalPrompt, finalNames, finalError));
    }
  }

  /**
   * Shows the entries of the table list with a check box, so it is clear which tables are chosen.
   */
  private static class CheckRenderer
    extends JCheckBox
    implements ListCellRenderer<String>
  {
    CheckRenderer()
    {
      setOpaque(true);
    }

    @Override
    public Component getListCellRendererComponent(JList<? extends String> list, String value, int index, boolean isSelected, boolean cellHasFocus)
    {
      setText(value);
      setSelected(isSelected);
      setFont(list.getFont());
      setBackground(list.getBackground());
      setForeground(list.getForeground());
      return this;
    }
  }

  /**
   * Lets the user choose tables from a (long) list. A click selects or deselects a table.
   */
  private static class TableChooser
    extends JPanel
  {
    private final List<String> allNames;
    private final Set<String> chosen;
    private final DefaultListModel<String> model = new DefaultListModel<>();
    private final JList<String> list;
    private final JTextField filter = new JTextField();
    private boolean updating;

    TableChooser(List<String> names, Set<String> alreadyChosen)
    {
      super(new BorderLayout(0, 6));
      this.allNames = names;
      this.chosen = new LinkedHashSet<>(alreadyChosen);

      list = new JList<>(model);
      list.setCellRenderer(new CheckRenderer());
      list.setSelectionModel(new DefaultListSelectionModel()
      {
        @Override
        public void setSelectionInterval(int index0, int index1)
        {
          if (index0 == index1 && isSelectedIndex(index0))
          {
            super.removeSelectionInterval(index0, index1);
          }
          else
          {
            super.addSelectionInterval(index0, index1);
          }
        }
      });
      list.addListSelectionListener(e ->
      {
        if (updating) return;
        for (int i = 0; i < model.size(); i++)
        {
          String name = model.get(i);
          if (list.isSelectedIndex(i)) chosen.add(name); else chosen.remove(name);
        }
      });

      JTextArea hint = new JTextArea(ResourceMgr.getString("MsgAiChooseTablesHint"));
      hint.setEditable(false);
      hint.setOpaque(false);
      hint.setLineWrap(true);
      hint.setWrapStyleWord(true);

      JPanel filterPanel = new JPanel(new BorderLayout(6, 0));
      filterPanel.add(new JLabel(ResourceMgr.getString("LblAiTableFilter")), BorderLayout.WEST);
      filterPanel.add(filter, BorderLayout.CENTER);
      filter.getDocument().addDocumentListener(new DocumentListener()
      {
        @Override
        public void insertUpdate(DocumentEvent e)
        {
          applyFilter();
        }

        @Override
        public void removeUpdate(DocumentEvent e)
        {
          applyFilter();
        }

        @Override
        public void changedUpdate(DocumentEvent e)
        {
          applyFilter();
        }
      });

      JPanel top = new JPanel(new BorderLayout(0, 6));
      top.add(hint, BorderLayout.NORTH);
      top.add(filterPanel, BorderLayout.SOUTH);
      add(top, BorderLayout.NORTH);
      add(new JScrollPane(list), BorderLayout.CENTER);
      setPreferredSize(new Dimension(420, 380));
      applyFilter();
    }

    private void applyFilter()
    {
      String text = filter.getText().trim().toLowerCase(Locale.ROOT);
      updating = true;
      try
      {
        model.clear();
        for (String name : allNames)
        {
          if (text.isEmpty() || name.toLowerCase(Locale.ROOT).contains(text)) model.addElement(name);
        }
        list.clearSelection();
        for (int i = 0; i < model.size(); i++)
        {
          if (chosen.contains(model.get(i))) list.addSelectionInterval(i, i);
        }
      }
      finally
      {
        updating = false;
      }
    }

    Set<String> getChosen()
    {
      return chosen;
    }
  }
}
