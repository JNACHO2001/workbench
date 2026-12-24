package workbench.gui.editor;

/*
 * SyntaxUtilities.java - Utility functions used by syntax colorizing
 * Copyright (C) 1999 Slava Pestov
 *
 * You may use and modify this package for any purpose. Redistribution is
 * permitted, in both source and binary form, provided that this notice
 * remains intact in all source distributions of this package.
 */
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;

import javax.swing.UIManager;
import javax.swing.text.Segment;
import javax.swing.text.TabExpander;
import javax.swing.text.Utilities;

import workbench.resource.GuiSettings;
import workbench.resource.Settings;

import static workbench.gui.editor.SyntaxStyle.*;

/**
 * Class with several utility functions used by jEdit's syntax colorizing subsystem.
 *
 * @author Slava Pestov
 */
public class SyntaxUtilities
{
  // The default colors for a dark editor background (the default colors are too dark to be read there)
  static final Color DARK_KEYWORD1 = new Color(0x6CB2FF);
  static final Color DARK_KEYWORD2 = new Color(0xD58CF2);
  static final Color DARK_KEYWORD3 = new Color(0x8FD18F);
  static final Color DARK_DATATYPE = new Color(0xF0A07C);
  static final Color DARK_INVALID = new Color(0xFF6B6B);

  public static int findMatch(Segment line, String needle, int startAt, boolean ignoreCase)
  {
    char[] haystack = line.array;
    int needleLen = needle.length();

    int searchPos = 0;
    int textLength = line.offset + line.count;
    if (textLength > haystack.length)
    {
      textLength = haystack.length;
    }

    for (int textPos = line.offset + startAt; textPos < textLength; textPos++)
    {
      char c1 = haystack[textPos];
      char c2 = needle.charAt(searchPos);

      if (ignoreCase)
      {
        c1 = Character.toUpperCase(c1);
        c2 = Character.toUpperCase(c2);
      }

      if (c1 == c2)
      {
        searchPos++;
        if (searchPos == needleLen)
        {
          return (textPos + 1) - needleLen - line.offset;
        }
      }
      else
      {
        textPos -= searchPos;
        searchPos = 0;
      }
    }
    return -1;
  }

  /**
   * Checks if a subregion of a <code>Segment</code> is equal to a
   * character array.
   *
   * @param ignoreCase True if case should be ignored, false otherwise
   * @param text       The segment
   * @param offset     The offset into the segment
   * @param match      The character array to match
   */
  public static boolean regionMatches(boolean ignoreCase, Segment text, int offset, char[] match)
  {
    int length = offset + match.length;
    char[] textArray = text.array;
    if (length > text.offset + text.count)
    {
      return false;
    }
    for (int i = offset, j = 0; i < length; i++, j++)
    {
      char c1 = textArray[i];
      char c2 = match[j];
      if (ignoreCase)
      {
        c1 = Character.toUpperCase(c1);
        c2 = Character.toUpperCase(c2);
      }
      if (c1 != c2)
      {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns the default style table.
   *
   * This can be passed to the <code>setStyles()</code> method of <code>SyntaxDocument</code>
   * to use the default syntax styles.
   */
  public static SyntaxStyle[] getDefaultSyntaxStyles()
  {
    SyntaxStyle[] styles = new SyntaxStyle[Token.ID_COUNT];

    Color background = Settings.getInstance().getEditorBackgroundColor();
    if (background == null)
    {
      background = UIManager.getColor("TextArea.background");
    }
    Color commentColor = getDefaultCommentColor(background);
    boolean dark = isDarkBackground(background);

    // Block comments
    styles[Token.COMMENT1] = getStyle(COMMENT1, commentColor, Font.ITALIC);

    // Single line comments
    styles[Token.COMMENT2] = getStyle(COMMENT2, commentColor, Font.ITALIC);

    // Standard SQL Keywords
    styles[Token.KEYWORD1] = getStyle(KEYWORD1, dark ? DARK_KEYWORD1 : Color.BLUE, Font.PLAIN);

    // workbench commands
    styles[Token.KEYWORD2] = getStyle(KEYWORD2, dark ? DARK_KEYWORD2 : Color.MAGENTA, Font.PLAIN);

    // functions
    styles[Token.KEYWORD3] = getStyle(KEYWORD3, dark ? DARK_KEYWORD3 : new Color(0,150,0), Font.PLAIN);

    styles[Token.STRING_LITERAL] = getStyle(LITERAL1, Settings.getInstance().getEditorTextColor(), Font.PLAIN);
    styles[Token.QUOTED_IDENTIFIER] = getStyle(LITERAL2, null, Font.PLAIN);

    styles[Token.DATATYPE] = getStyle(DATATYPE, dark ? DARK_DATATYPE : new Color(153,0,51), Font.PLAIN);
    styles[Token.OPERATOR] = getStyle(OPERATOR, Settings.getInstance().getEditorTextColor(), Font.PLAIN);

    // Not used
    styles[Token.INVALID] = getStyle(INVALID, dark ? DARK_INVALID : Color.RED, Font.PLAIN);

    return styles;
  }

  /**
   * Returns the default color for comments.
   *
   * The plain gray of earlier versions is hard to read on a white background,
   * so a darker gray is used unless the editor has a dark background.
   * Colors that were chosen by the user are not affected by this.
   */
  static Color getDefaultCommentColor(Color background)
  {
    if (isDarkBackground(background)) return Color.GRAY;
    return new Color(96, 96, 96);
  }

  /**
   * Checks if the given editor background is dark, so that light colors are needed to read the text.
   */
  static boolean isDarkBackground(Color background)
  {
    if (background == null) return false;
    double luminance = 0.299 * background.getRed() + 0.587 * background.getGreen() + 0.114 * background.getBlue();
    return luminance < 128;
  }

  private static SyntaxStyle getStyle(String suffix, Color defaultColor, int defaultStyle)
  {
    Color color = Settings.getInstance().getColor(PREFIX_COLOR + suffix, defaultColor);
    int style = GuiSettings.getFontStyle(PREFIX_STYLE + suffix, defaultStyle);
    return new SyntaxStyle(color, style);
  }

  /**
   * Paints the specified line onto the graphics context. Note that this
   * method munges the offset and count values of the segment.
   *
   * @param line     The line segment
   * @param tokens   The token list for the line
   * @param styles   The syntax style list
   * @param expander The tab expander used to determine tab stops. May
   *                 be null
   * @param gfx      The graphics context
   * @param x        The x co-ordinate
   * @param y        The y co-ordinate
   * @param addwidth Additional spacing to be added to the line width
   *
   * @return The x co-ordinate, plus the width of the painted string
   */
  public static float paintSyntaxLine(Segment line,
                                      Token tokens,
                                      SyntaxStyle[] styles,
                                      TabExpander expander,
                                      Graphics2D gfx,
                                      float x, float y,
                                      int addwidth)
  {
    if (tokens == null) return x;

    Font defaultFont = gfx.getFont();
    Color defaultColor = gfx.getColor();

    while (true)
    {
      if (tokens == null)
      {
        gfx.setColor(defaultColor);
        gfx.setFont(defaultFont);
        break;
      }

      if (tokens.id == Token.NULL)
      {
        gfx.setColor(defaultColor);
        gfx.setFont(defaultFont);
      }
      else
      {
        styles[tokens.id].setGraphicsFlags(gfx, defaultFont);
      }
      line.count = tokens.length;
      x = Utilities.drawTabbedText(line, x, y, gfx, expander, addwidth);
      line.offset += tokens.length;

      tokens = tokens.next;
    }

    return x;
  }

}
