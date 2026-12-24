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
package workbench.gui.editor;

import java.awt.Color;

import javax.swing.text.Segment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class SyntaxUtilitiesTest
{

  @Test
  public void testDefaultCommentColor()
  {
    // dark gray on a light background: readable (contrast of at least 4.5:1 against white)
    Color light = SyntaxUtilities.getDefaultCommentColor(Color.WHITE);
    assertTrue(light.getRed() < 110, "comments should be darker than plain gray");
    assertEquals(light.getRed(), light.getGreen());
    assertEquals(light.getRed(), light.getBlue());
    assertEquals(light, SyntaxUtilities.getDefaultCommentColor(null));

    // on a dark background the lighter gray is kept
    assertEquals(Color.GRAY, SyntaxUtilities.getDefaultCommentColor(new Color(43, 43, 43)));
    assertEquals(Color.GRAY, SyntaxUtilities.getDefaultCommentColor(Color.BLACK));
  }

  @Test
  public void testDarkBackground()
  {
    assertFalse(SyntaxUtilities.isDarkBackground(null));
    assertFalse(SyntaxUtilities.isDarkBackground(Color.WHITE));
    assertFalse(SyntaxUtilities.isDarkBackground(new Color(246, 247, 249)));
    assertTrue(SyntaxUtilities.isDarkBackground(Color.BLACK));
    assertTrue(SyntaxUtilities.isDarkBackground(new Color(29, 31, 35)));

    // the colors for a dark background must be readable there (clearly lighter than the background)
    Color bg = new Color(29, 31, 35);
    for (Color c : new Color[] { SyntaxUtilities.DARK_KEYWORD1, SyntaxUtilities.DARK_KEYWORD2, SyntaxUtilities.DARK_KEYWORD3, SyntaxUtilities.DARK_DATATYPE, SyntaxUtilities.DARK_INVALID })
    {
      double luminance = 0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue();
      double bgLuminance = 0.299 * bg.getRed() + 0.587 * bg.getGreen() + 0.114 * bg.getBlue();
      assertTrue(luminance - bgLuminance > 90, "color " + c + " is too dark for a dark background");
    }
  }

  @Test
  public void testRegionMatchStart()
  {
    String lineText = "this is a line with some text in it.";
    Segment line = new Segment(lineText.toCharArray(), 0, lineText.length());
    int pos = SyntaxUtilities.findMatch(line, "line", 0, true);
    assertEquals(10, pos);

    pos = SyntaxUtilities.findMatch(line, "xline", 0, true);
    assertEquals(-1, pos);

    pos = SyntaxUtilities.findMatch(line, "this", 0, true);
    assertEquals(0, pos);

    pos = SyntaxUtilities.findMatch(line, "it.", 0, true);
    assertEquals(33, pos);

    lineText = "Line 1 Text\nLine 2 foo\nLine 4 bar\n";
    line = new Segment(lineText.toCharArray(), 0, 11);

    pos = SyntaxUtilities.findMatch(line, "foo", 0, true);
    assertEquals(-1, pos);

    line.offset = 12;
    line.count = 10;
    pos = SyntaxUtilities.findMatch(line, "foo", 0, true);
    assertEquals(7, pos);
  }
}
