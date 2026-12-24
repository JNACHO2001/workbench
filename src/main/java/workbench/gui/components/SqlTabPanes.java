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
package workbench.gui.components;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.event.MouseListener;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

import workbench.interfaces.Moveable;

/**
 * The container for the tabs of the main window.
 * <p>
 * Usually it shows a single {@link WbTabbedPane}. When the user splits the view, a second tabbed pane
 * is shown to the right of the first one (never more than two), each with its own tabs.
 * <p>
 * To the outside all tabs of both panes behave as <b>one</b> list: the tabs of the left pane come first,
 * followed by the tabs of the right pane. All methods that take or return a tab index use that "global" index,
 * so the code that deals with the tabs does not need to know about the second pane.
 * <p>
 * The "active" pane is the one that has the focus (or in which the user selected a tab last).
 * {@link #getSelectedIndex()} returns the selected tab of the active pane.
 *
 * @see #moveToOtherPane(int)
 */
public class SqlTabPanes
  extends JPanel
{
  public static final int MAX_PANES = 2;

  private final WbTabbedPane left;
  private WbTabbedPane right;
  private JSplitPane splitPane;
  private WbTabbedPane active;

  private final List<ChangeListener> changeListeners = new CopyOnWriteArrayList<>();
  private final List<MouseListener> tabMouseListeners = new ArrayList<>();
  private final ChangeListener paneListener = this::paneChanged;
  private final PropertyChangeListener focusListener = this::focusChanged;

  private TabCloser tabCloser;
  private Moveable mover;
  private boolean hideDisabled = true;
  private boolean paneEnabled = true;

  // while the container itself modifies the panes, events of the inactive pane are not "user events"
  private int internalOperation;

  private int currentIndex = -1;
  private int previousIndex = -1;

  public SqlTabPanes()
  {
    super(new BorderLayout());
    setOpaque(false);
    left = createPane();
    active = left;
    add(left, BorderLayout.CENTER);
  }

  private WbTabbedPane createPane()
  {
    final WbTabbedPane pane = new WbTabbedPane();
    if (left != null)
    {
      pane.setTabPlacement(left.getTabPlacement());
      pane.setTabLayoutPolicy(left.getTabLayoutPolicy());
    }
    pane.hideDisabledButtons(hideDisabled);
    pane.setEnabled(paneEnabled);
    pane.addChangeListener(paneListener);
    for (MouseListener l : tabMouseListeners)
    {
      pane.addMouseListener(l);
    }
    if (tabCloser != null)
    {
      pane.showCloseButton(new PaneCloser(pane));
    }
    if (mover != null)
    {
      pane.enableDragDropReordering(new PaneMover(pane));
    }
    return pane;
  }

  @Override
  public void addNotify()
  {
    super.addNotify();
    KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("permanentFocusOwner", focusListener);
  }

  @Override
  public void removeNotify()
  {
    KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener("permanentFocusOwner", focusListener);
    super.removeNotify();
  }

  // <editor-fold defaultstate="collapsed" desc="Index handling">

  private record Location(WbTabbedPane pane, int local) {}

  private int offset(WbTabbedPane pane)
  {
    return pane == right ? left.getTabCount() : 0;
  }

  private Location locate(int index)
  {
    if (index < 0) return null;
    int leftCount = left.getTabCount();
    if (index < leftCount) return new Location(left, index);
    if (right != null && index - leftCount < right.getTabCount())
    {
      return new Location(right, index - leftCount);
    }
    return null;
  }

  private Location locateOrFail(int index)
  {
    Location loc = locate(index);
    if (loc == null) throw new IndexOutOfBoundsException("Tab index " + index + " is out of range (0-" + (getTabCount() - 1) + ")");
    return loc;
  }

  private WbTabbedPane paneFor(Component c)
  {
    if (c == null) return null;
    if (SwingUtilities.isDescendingFrom(c, left)) return left;
    if (right != null && SwingUtilities.isDescendingFrom(c, right)) return right;
    return null;
  }

  /**
   * The global index of the given component, or -1 if it is not displayed in one of the tabs.
   */
  public int indexOfComponent(Component c)
  {
    int index = left.indexOfComponent(c);
    if (index > -1) return index;
    if (right != null)
    {
      index = right.indexOfComponent(c);
      if (index > -1) return left.getTabCount() + index;
    }
    return -1;
  }

  /**
   * The tabbed pane in which the tab with the given (global) index is displayed.
   */
  public JTabbedPane getPaneAt(int index)
  {
    return locateOrFail(index).pane();
  }

  /**
   * The index of the tab inside its own tabbed pane.
   */
  public int getLocalIndex(int index)
  {
    return locateOrFail(index).local();
  }

  public boolean isTabPane(Object source)
  {
    return source != null && (source == left || source == right);
  }

  /**
   * The global index of the tab at the given location in a tab pane (e.g. the source of a mouse event).
   *
   * @return -1 if there is no tab at the location or the source is not one of the panes
   */
  public int indexAtLocation(Object source, int x, int y)
  {
    if (!isTabPane(source)) return -1;
    WbTabbedPane pane = (WbTabbedPane)source;
    int local = pane.indexAtLocation(x, y);
    if (local < 0) return -1;
    return offset(pane) + local;
  }

  /**
   * The index where a new tab should be appended: at the end of the active pane.
   */
  public int getAppendIndex()
  {
    return offset(active) + active.getTabCount();
  }

  // </editor-fold>

  // <editor-fold defaultstate="collapsed" desc="JTabbedPane like API (global indexes)">

  public int getTabCount()
  {
    return left.getTabCount() + (right == null ? 0 : right.getTabCount());
  }

  public int getSelectedIndex()
  {
    int local = active.getSelectedIndex();
    if (local < 0) return -1;
    return offset(active) + local;
  }

  public void setSelectedIndex(int index)
  {
    Location loc = locateOrFail(index);
    boolean paneChanged = loc.pane() != active;
    internalOperation++;
    try
    {
      active = loc.pane();
      int before = loc.pane().getSelectedIndex();
      loc.pane().setSelectedIndex(loc.local());
      if (paneChanged && before == loc.local())
      {
        // no event was sent by the pane, but the active tab has changed nonetheless
        fireStateChanged();
      }
    }
    finally
    {
      internalOperation--;
    }
  }

  /**
   * Make the pane that shows the given tab the active one, without selecting a tab and without sending an event.
   */
  public void activatePaneAt(int index)
  {
    Location loc = locate(index);
    if (loc != null) active = loc.pane();
  }

  /**
   * Make the given tab pane (e.g. the source of a mouse event) the active one, without sending an event.
   */
  public void activatePane(Object source)
  {
    if (source == left || (right != null && source == right)) active = (WbTabbedPane)source;
  }

  public Component getSelectedComponent()
  {
    return active.getSelectedComponent();
  }

  public void setSelectedComponent(Component c)
  {
    int index = indexOfComponent(c);
    if (index < 0) throw new IllegalArgumentException("component not found in tabbed pane");
    setSelectedIndex(index);
  }

  public Component getComponentAt(int index)
  {
    Location loc = locateOrFail(index);
    return loc.pane().getComponentAt(loc.local());
  }

  public String getTitleAt(int index)
  {
    Location loc = locateOrFail(index);
    return loc.pane().getTitleAt(loc.local());
  }

  public void setForegroundAt(int index, Color fg)
  {
    Location loc = locateOrFail(index);
    loc.pane().setForegroundAt(loc.local(), fg);
  }

  public void setCloseButtonEnabled(int index, boolean flag)
  {
    Location loc = locate(index);
    if (loc != null) loc.pane().setCloseButtonEnabled(loc.local(), flag);
  }

  /**
   * Insert a tab at the given global index.
   * <p>
   * If the index is exactly the border between the two panes, the tab is added to the active pane.
   */
  public void addTabAt(Component c, int index)
  {
    int leftCount = left.getTabCount();
    if (index < 0) index = getAppendIndex();

    WbTabbedPane target;
    int local;
    if (right == null || index < leftCount)
    {
      target = left;
      local = Math.min(index, leftCount);
    }
    else if (index > leftCount)
    {
      target = right;
      local = Math.min(index - leftCount, right.getTabCount());
    }
    else if (active == left)
    {
      target = left;
      local = leftCount;
    }
    else
    {
      target = right;
      local = 0;
    }
    internalOperation++;
    try
    {
      target.add(c, local);
    }
    finally
    {
      internalOperation--;
    }
    refreshIndexes();
  }

  /**
   * Remove the tab (but do not dispose the panel). If one of the two panes gets empty, the view is un-split.
   */
  public void removeTabAt(int index)
  {
    Location loc = locateOrFail(index);
    WbTabbedPane pane = loc.pane();
    boolean wasActive = (pane == active);

    pane.removeTabAt(loc.local());
    previousIndex = -1;

    if (right != null && pane.getTabCount() == 0)
    {
      WbTabbedPane other = (pane == left ? right : left);
      Component selected = wasActive ? other.getSelectedComponent() : active.getSelectedComponent();
      unsplit(selected);
    }
    else
    {
      currentIndex = getSelectedIndex();
    }
  }

  public void removeAllTabs()
  {
    internalOperation++;
    try
    {
      if (right != null)
      {
        right.removeAll();
        removeSplitPane();
      }
      left.removeAll();
      active = left;
    }
    finally
    {
      internalOperation--;
    }
    previousIndex = -1;
    currentIndex = -1;
  }

  public int getPreviousTabIndex()
  {
    return previousIndex;
  }

  public int getTabHeight()
  {
    return left.getTabHeight();
  }

  public void showCloseButton(TabCloser closer)
  {
    this.tabCloser = closer;
    left.showCloseButton(closer == null ? null : new PaneCloser(left));
    if (right != null)
    {
      right.showCloseButton(closer == null ? null : new PaneCloser(right));
    }
  }

  public void hideDisabledButtons(boolean flag)
  {
    hideDisabled = flag;
    left.hideDisabledButtons(flag);
    if (right != null) right.hideDisabledButtons(flag);
  }

  @Override
  public void setEnabled(boolean flag)
  {
    super.setEnabled(flag);
    paneEnabled = flag;
    left.setEnabled(flag);
    if (right != null) right.setEnabled(flag);
  }

  public void setTabPlacement(int placement)
  {
    left.setTabPlacement(placement);
    if (right != null) right.setTabPlacement(placement);
  }

  public void setTabLayoutPolicy(int policy)
  {
    left.setTabLayoutPolicy(policy);
    if (right != null) right.setTabLayoutPolicy(policy);
  }

  public void enableDragDropReordering(Moveable aMover)
  {
    this.mover = aMover;
    left.enableDragDropReordering(new PaneMover(left));
    if (right != null) right.enableDragDropReordering(new PaneMover(right));
  }

  public void addTabMouseListener(MouseListener l)
  {
    tabMouseListeners.add(l);
    left.addMouseListener(l);
    if (right != null) right.addMouseListener(l);
  }

  public void addChangeListener(ChangeListener l)
  {
    changeListeners.add(l);
  }

  public void removeChangeListener(ChangeListener l)
  {
    changeListeners.remove(l);
  }

  // </editor-fold>

  // <editor-fold defaultstate="collapsed" desc="Split handling">

  public boolean isSplit()
  {
    return right != null;
  }

  public boolean isInRightPane(int index)
  {
    Location loc = locate(index);
    return loc != null && loc.pane() == right;
  }

  /**
   * Check if the tab with the given index can be moved to the other pane.
   * <p>
   * A tab in the left pane can only be moved if it's not the last one in that pane.
   */
  public boolean canMoveToOtherPane(int index)
  {
    Location loc = locate(index);
    if (loc == null) return false;
    if (loc.pane() == left) return left.getTabCount() > 1;
    return true;
  }

  /**
   * Move the tab with the given (global) index to the other pane.
   * <p>
   * If the view is not split yet, it will be split and the tab is shown in the new (right) pane.
   * If a tab is moved out of the right pane and that pane is empty afterwards, the view is un-split.
   * <p>
   * As the tab order (all tabs of the left pane, then the tabs of the right pane) changes,
   * the index of the tab changes as well.
   *
   * @return the new global index of the tab, -1 if it could not be moved
   */
  public int moveToOtherPane(int index)
  {
    if (!canMoveToOtherPane(index)) return -1;

    Location loc = locate(index);
    Component c = loc.pane().getComponentAt(loc.local());

    internalOperation++;
    try
    {
      if (loc.pane() == left)
      {
        splitView();
        left.removeTabAt(loc.local());
        right.add(c, 0);
        active = right;
        right.setSelectedComponent(c);
      }
      else
      {
        right.removeTabAt(loc.local());
        left.add(c, left.getTabCount());
        active = left;
        left.setSelectedComponent(c);
        if (right.getTabCount() == 0)
        {
          removeSplitPane();
        }
      }
    }
    finally
    {
      internalOperation--;
    }
    previousIndex = -1;
    int newIndex = indexOfComponent(c);
    fireStateChanged();
    return newIndex;
  }

  /**
   * The number of tabs that are shown in the right pane (0 if the view is not split).
   */
  public int getRightPaneTabCount()
  {
    return right == null ? 0 : right.getTabCount();
  }

  /**
   * Split the view and show the last {@code rightCount} tabs in the right pane.
   * <p>
   * The order of the tabs does not change, so the global index of all tabs stays the same.
   * Nothing happens if the view is already split or if the number of tabs is invalid
   * (at least one tab must remain in the left pane).
   *
   * @return true if the view was split
   */
  public boolean splitAt(int rightCount)
  {
    int total = getTabCount();
    if (right != null || rightCount < 1 || rightCount >= total) return false;

    List<Component> toMove = new ArrayList<>(rightCount);
    for (int i = total - rightCount; i < total; i++)
    {
      toMove.add(left.getComponentAt(i));
    }

    internalOperation++;
    try
    {
      splitView();
      for (Component c : toMove)
      {
        left.remove(c);
        right.add(c, right.getTabCount());
      }
    }
    finally
    {
      internalOperation--;
    }
    previousIndex = -1;
    currentIndex = getSelectedIndex();
    return true;
  }

  /**
   * The position of the divider between the two panes as a value between 0 and 1.
   *
   * @return -1 if the view is not split (or not displayed yet)
   */
  public double getDividerRatio()
  {
    if (splitPane == null) return -1;
    int available = splitPane.getWidth() - splitPane.getDividerSize();
    if (available <= 0) return -1;
    return (double)splitPane.getDividerLocation() / available;
  }

  /**
   * Set the position of the divider between the two panes.
   *
   * @param ratio a value between 0 and 1. Invalid values are ignored.
   */
  public void setDividerRatio(double ratio)
  {
    if (splitPane == null || ratio <= 0 || ratio >= 1) return;
    final JSplitPane pane = splitPane;
    // the size of the split pane is only known after the layout has been done
    SwingUtilities.invokeLater(() -> pane.setDividerLocation(ratio));
  }

  /**
   * Show all tabs in a single pane again. The order of the tabs does not change.
   */
  public void unsplit()
  {
    if (right == null) return;
    unsplit(active.getSelectedComponent());
  }

  private void unsplit(Component selected)
  {
    internalOperation++;
    try
    {
      List<Component> toMove = new ArrayList<>();
      for (int i = 0; i < right.getTabCount(); i++)
      {
        toMove.add(right.getComponentAt(i));
      }
      for (Component c : toMove)
      {
        right.remove(c);
        left.add(c, left.getTabCount());
      }
      removeSplitPane();
      active = left;
      if (selected != null && left.indexOfComponent(selected) > -1)
      {
        left.setSelectedComponent(selected);
      }
    }
    finally
    {
      internalOperation--;
    }
    previousIndex = -1;
    fireStateChanged();
  }

  private void splitView()
  {
    if (right != null) return;

    right = createPane();
    splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, true);
    splitPane.setBorder(null);
    splitPane.setResizeWeight(0.5);
    splitPane.setOneTouchExpandable(false);

    super.removeAll();
    splitPane.setLeftComponent(left);
    splitPane.setRightComponent(right);
    add(splitPane, BorderLayout.CENTER);
    revalidate();
    SwingUtilities.invokeLater(() -> {
      if (splitPane != null) splitPane.setDividerLocation(0.5);
    });
  }

  private void removeSplitPane()
  {
    if (right == null) return;
    right.removeChangeListener(paneListener);
    super.removeAll();
    splitPane.removeAll();
    splitPane = null;
    right = null;
    add(left, BorderLayout.CENTER);
    revalidate();
    repaint();
  }

  // </editor-fold>

  // <editor-fold defaultstate="collapsed" desc="Events">

  private void paneChanged(ChangeEvent e)
  {
    if (!(e.getSource() instanceof WbTabbedPane pane)) return;

    if (pane != active)
    {
      // Changes in the inactive pane that are caused by this class are of no interest.
      // If the user selected a tab in the inactive pane, that pane gets the active one.
      if (internalOperation > 0) return;
      active = pane;
    }
    fireStateChanged();
  }

  private void focusChanged(PropertyChangeEvent evt)
  {
    if (right == null || internalOperation > 0) return;
    if (!(evt.getNewValue() instanceof Component newOwner)) return;

    WbTabbedPane pane = paneFor(newOwner);
    if (pane != null && pane != active && pane.getTabCount() > 0)
    {
      active = pane;
      fireStateChanged();
    }
  }

  private void refreshIndexes()
  {
    currentIndex = getSelectedIndex();
  }

  private void fireStateChanged()
  {
    int now = getSelectedIndex();
    if (now != currentIndex)
    {
      previousIndex = currentIndex;
      currentIndex = now;
    }
    ChangeEvent event = new ChangeEvent(this);
    for (ChangeListener l : changeListeners)
    {
      l.stateChanged(event);
    }
  }

  // </editor-fold>

  /**
   * Translates the (local) indexes of one pane to the global indexes used by the client.
   */
  private class PaneCloser
    implements TabCloser
  {
    private final WbTabbedPane pane;

    PaneCloser(WbTabbedPane pane)
    {
      this.pane = pane;
    }

    @Override
    public boolean canCloseTab(int index)
    {
      return tabCloser != null && tabCloser.canCloseTab(offset(pane) + index);
    }

    @Override
    public void tabCloseButtonClicked(int index)
    {
      if (tabCloser != null) tabCloser.tabCloseButtonClicked(offset(pane) + index);
    }
  }

  private class PaneMover
    implements Moveable
  {
    private final WbTabbedPane pane;

    PaneMover(WbTabbedPane pane)
    {
      this.pane = pane;
    }

    @Override
    public boolean startMove(int index)
    {
      return mover != null && mover.startMove(offset(pane) + index);
    }

    @Override
    public void endMove(int finalIndex)
    {
      if (mover != null) mover.endMove(offset(pane) + finalIndex);
    }

    @Override
    public boolean moveTab(int oldIndex, int newIndex)
    {
      return mover != null && mover.moveTab(offset(pane) + oldIndex, offset(pane) + newIndex);
    }

    @Override
    public void moveCancelled()
    {
      if (mover != null) mover.moveCancelled();
    }
  }
}
