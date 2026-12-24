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

import java.awt.Component;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JPanel;

import workbench.WbTestCase;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class SqlTabPanesTest
  extends WbTestCase
{
  public SqlTabPanesTest()
  {
    super("SqlTabPanesTest");
  }

  private JPanel panel(String name)
  {
    JPanel p = new JPanel();
    p.setName(name);
    return p;
  }

  private SqlTabPanes create(int count)
  {
    SqlTabPanes tabs = new SqlTabPanes();
    for (int i = 0; i < count; i++)
    {
      tabs.addTabAt(panel("p" + i), tabs.getAppendIndex());
    }
    return tabs;
  }

  private List<String> names(SqlTabPanes tabs)
  {
    List<String> result = new ArrayList<>();
    for (int i = 0; i < tabs.getTabCount(); i++)
    {
      result.add(tabs.getComponentAt(i).getName());
    }
    return result;
  }

  @Test
  public void testSinglePane()
  {
    SqlTabPanes tabs = create(3);
    assertFalse(tabs.isSplit());
    assertEquals(3, tabs.getTabCount());
    assertEquals(List.of("p0", "p1", "p2"), names(tabs));
    assertEquals(3, tabs.getAppendIndex());
    assertEquals(tabs.getPaneAt(0), tabs.getPaneAt(2));
    tabs.setSelectedIndex(1);
    assertEquals(1, tabs.getSelectedIndex());
  }

  @Test
  public void testSplit()
  {
    SqlTabPanes tabs = create(4);
    tabs.setSelectedIndex(1);
    Component moved = tabs.getComponentAt(1);

    assertTrue(tabs.canMoveToOtherPane(1));
    int newIndex = tabs.moveToOtherPane(1);

    assertTrue(tabs.isSplit());
    assertEquals(4, tabs.getTabCount());
    // the moved tab is the first one in the right pane, so it is placed behind the remaining left tabs
    assertEquals(List.of("p0", "p2", "p3", "p1"), names(tabs));
    assertEquals(3, newIndex);
    assertSame(moved, tabs.getComponentAt(newIndex));
    assertTrue(tabs.isInRightPane(newIndex));
    assertFalse(tabs.isInRightPane(0));
    assertNotSame(tabs.getPaneAt(0), tabs.getPaneAt(newIndex));
    assertEquals(0, tabs.getLocalIndex(newIndex));
    assertEquals(2, tabs.getLocalIndex(2));

    // the moved tab is selected and the right pane is active
    assertEquals(newIndex, tabs.getSelectedIndex());

    // selecting a tab of the other pane switches the active pane
    tabs.setSelectedIndex(0);
    assertEquals(0, tabs.getSelectedIndex());
    tabs.setSelectedIndex(newIndex);
    assertEquals(newIndex, tabs.getSelectedIndex());
  }

  @Test
  public void testNeverEmptyLeftPane()
  {
    SqlTabPanes tabs = create(1);
    assertFalse(tabs.canMoveToOtherPane(0));
    assertEquals(-1, tabs.moveToOtherPane(0));
    assertFalse(tabs.isSplit());

    tabs = create(2);
    assertTrue(tabs.canMoveToOtherPane(0));
    tabs.moveToOtherPane(0);
    assertTrue(tabs.isSplit());
    // only one tab is left in the left pane: it cannot be moved
    assertFalse(tabs.canMoveToOtherPane(0));
    assertTrue(tabs.canMoveToOtherPane(1));
  }

  @Test
  public void testMoveBack()
  {
    SqlTabPanes tabs = create(3);
    int idx = tabs.moveToOtherPane(0);
    assertEquals(List.of("p1", "p2", "p0"), names(tabs));
    assertTrue(tabs.isSplit());

    int back = tabs.moveToOtherPane(idx);
    // right pane is empty now
    assertFalse(tabs.isSplit());
    assertEquals(List.of("p1", "p2", "p0"), names(tabs));
    assertEquals(2, back);
    assertEquals(back, tabs.getSelectedIndex());
  }

  @Test
  public void testUnsplit()
  {
    SqlTabPanes tabs = create(4);
    tabs.moveToOtherPane(3);
    tabs.moveToOtherPane(2);
    // p2 and p3 are on the right: the first one moved is now behind the second
    assertEquals(List.of("p0", "p1", "p2", "p3"), names(tabs));
    assertTrue(tabs.isSplit());
    Component selected = tabs.getSelectedComponent();

    tabs.unsplit();
    assertFalse(tabs.isSplit());
    assertEquals(List.of("p0", "p1", "p2", "p3"), names(tabs));
    assertSame(selected, tabs.getSelectedComponent());
    assertEquals(tabs.getPaneAt(0), tabs.getPaneAt(3));
  }

  @Test
  public void testRemoveLastTabOfRightPane()
  {
    SqlTabPanes tabs = create(3);
    int idx = tabs.moveToOtherPane(2);
    assertTrue(tabs.isSplit());

    tabs.removeTabAt(idx);
    assertFalse(tabs.isSplit());
    assertEquals(List.of("p0", "p1"), names(tabs));
    assertTrue(tabs.getSelectedIndex() > -1);
  }

  @Test
  public void testRemoveTabsOfLeftPane()
  {
    SqlTabPanes tabs = create(3);
    tabs.moveToOtherPane(2);
    tabs.moveToOtherPane(1);
    assertEquals(List.of("p0", "p1", "p2"), names(tabs));
    assertTrue(tabs.isSplit());

    // removing the only tab of the left pane moves the tabs of the right pane to the left
    tabs.removeTabAt(0);
    assertFalse(tabs.isSplit());
    assertEquals(List.of("p1", "p2"), names(tabs));
    assertTrue(tabs.getSelectedIndex() > -1);
  }

  @Test
  public void testAddToActivePane()
  {
    SqlTabPanes tabs = create(3);
    tabs.moveToOtherPane(2);
    // active pane is the right one
    assertEquals(3, tabs.getAppendIndex());
    tabs.addTabAt(panel("new1"), tabs.getAppendIndex());
    assertEquals(List.of("p0", "p1", "p2", "new1"), names(tabs));
    assertTrue(tabs.isInRightPane(3));

    tabs.setSelectedIndex(0);
    // active pane is the left one: the new tab is added at the end of the left tabs
    int append = tabs.getAppendIndex();
    assertEquals(2, append);
    tabs.addTabAt(panel("new2"), append);
    assertEquals(List.of("p0", "p1", "new2", "p2", "new1"), names(tabs));
    assertFalse(tabs.isInRightPane(2));
    assertTrue(tabs.isInRightPane(3));
  }

  @Test
  public void testEvents()
  {
    SqlTabPanes tabs = create(3);
    int[] count = new int[1];
    tabs.addChangeListener(e ->
    {
      assertSame(tabs, e.getSource());
      count[0]++;
    });
    tabs.setSelectedIndex(2);
    assertEquals(1, count[0]);
    assertEquals(2, tabs.getSelectedIndex());
    assertEquals(0, tabs.getPreviousTabIndex());

    tabs.setSelectedIndex(2);
    assertEquals(1, count[0]);
  }


  @Test
  public void testSplitAt()
  {
    SqlTabPanes tabs = create(5);
    assertEquals(0, tabs.getRightPaneTabCount());

    assertFalse(tabs.splitAt(0));
    assertFalse(tabs.splitAt(5));
    assertFalse(tabs.splitAt(6));
    assertFalse(tabs.isSplit());

    assertTrue(tabs.splitAt(2));
    assertTrue(tabs.isSplit());
    assertEquals(2, tabs.getRightPaneTabCount());
    // the global order does not change
    assertEquals(List.of("p0", "p1", "p2", "p3", "p4"), names(tabs));
    assertFalse(tabs.isInRightPane(2));
    assertTrue(tabs.isInRightPane(3));
    assertTrue(tabs.isInRightPane(4));
    assertEquals(0, tabs.getLocalIndex(3));

    // already split
    assertFalse(tabs.splitAt(1));
    assertEquals(2, tabs.getRightPaneTabCount());

    tabs.setSelectedIndex(4);
    assertEquals(4, tabs.getSelectedIndex());
    tabs.setSelectedIndex(1);
    assertEquals(1, tabs.getSelectedIndex());

    tabs.unsplit();
    assertEquals(0, tabs.getRightPaneTabCount());
    assertEquals(List.of("p0", "p1", "p2", "p3", "p4"), names(tabs));
  }

  @Test
  public void testDividerRatio()
  {
    SqlTabPanes tabs = create(3);
    // not split
    assertEquals(-1, tabs.getDividerRatio());
    tabs.setDividerRatio(0.3);
    assertTrue(tabs.splitAt(1));
    // not displayed: the ratio is unknown
    assertEquals(-1, tabs.getDividerRatio());
    // invalid values must not fail
    tabs.setDividerRatio(0);
    tabs.setDividerRatio(1.5);
  }
  @Test
  public void testRemoveAll()
  {
    SqlTabPanes tabs = create(3);
    tabs.moveToOtherPane(2);
    tabs.removeAllTabs();
    assertFalse(tabs.isSplit());
    assertEquals(0, tabs.getTabCount());
    assertEquals(-1, tabs.getSelectedIndex());
    tabs.addTabAt(panel("x"), tabs.getAppendIndex());
    assertEquals(1, tabs.getTabCount());
  }
}
