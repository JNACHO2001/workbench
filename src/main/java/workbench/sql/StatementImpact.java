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
package workbench.sql;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Locale;
import java.util.Set;

import workbench.log.CallerInfo;
import workbench.log.LogMgr;
import workbench.resource.ResourceMgr;
import workbench.resource.Settings;

import workbench.db.JdbcUtils;
import workbench.db.WbConnection;

import workbench.util.CollectionUtil;
import workbench.util.SqlParsingUtil;
import workbench.util.SqlUtil;
import workbench.util.StringUtil;
import workbench.util.TableAlias;

/**
 * Tells the user what a statement is going to do before it is executed: how many rows an UPDATE or DELETE will change,
 * and whether a statement removes or changes the structure of the database.
 * <br/>
 * The number of rows is found with a SELECT COUNT(*) that has the same table and the same WHERE clause. The statement
 * itself is never changed or executed. For statements that can not be turned into such a query safely (joins,
 * CTEs, ORDER BY, LIMIT, RETURNING...) nothing is shown.
 *
 * @see SqlCommand#needConfirmation(workbench.db.WbConnection, java.lang.String)
 */
public final class StatementImpact
{
  /** Set to false to never run the SELECT COUNT(*) */
  public static final String PROP_COUNT_ROWS = "workbench.sql.confirm.countrows";

  /** How long (seconds) the counting may take. A longer query is cancelled and no number is shown. */
  public static final String PROP_COUNT_TIMEOUT = "workbench.sql.confirm.countrows.timeout";

  private static final int DEFAULT_TIMEOUT = 10;

  private static final Set<String> DESTRUCTIVE_VERBS = CollectionUtil.caseInsensitiveSet("DROP", "TRUNCATE", "ALTER");

  // these ALTER statements do not change the structure of the database
  private static final Set<String> HARMLESS_ALTER = CollectionUtil.caseInsensitiveSet("SESSION", "SYSTEM");

  private static final Set<String> TRAILING_CLAUSES = CollectionUtil.caseInsensitiveSet(
    "ORDER", "LIMIT", "OFFSET", "FETCH", "RETURNING", "OUTPUT", "FOR", "RETURN");

  private StatementImpact()
  {
  }

  /**
   * Checks if the statement removes or changes the structure of the database (DROP, TRUNCATE, ALTER).
   * <br/>
   * ALTER SESSION and ALTER SYSTEM do not count.
   *
   * @param con  the connection, may be null
   * @param sql  the statement
   */
  public static boolean isDestructive(WbConnection con, String sql)
  {
    if (StringUtil.isBlank(sql)) return false;

    SqlParsingUtil util = SqlParsingUtil.getInstance(con);
    String verb = util.getSqlVerb(sql);
    if (verb == null || !DESTRUCTIVE_VERBS.contains(verb)) return false;

    if ("ALTER".equalsIgnoreCase(verb))
    {
      String rest = util.stripVerb(util.stripStartingComment(sql)).strip();
      int end = 0;
      while (end < rest.length() && Character.isLetter(rest.charAt(end))) end++;
      String next = rest.substring(0, end);
      if (HARMLESS_ALTER.contains(next)) return false;
    }
    return true;
  }

  /**
   * Creates a SELECT COUNT(*) that returns the number of rows that a (simple) UPDATE or DELETE statement will change.
   *
   * @return the query, or null if the statement is not an UPDATE or DELETE on a single table that can be counted
   */
  public static String buildCountSql(WbConnection con, String sql)
  {
    if (StringUtil.isBlank(sql)) return null;

    SqlParsingUtil util = SqlParsingUtil.getInstance(con);
    String clean = SqlUtil.trimSemicolon(util.stripStartingComment(sql).strip()).strip();
    String verb = util.getSqlVerb(clean);
    if (verb == null) return null;

    boolean isDelete = "DELETE".equalsIgnoreCase(verb);
    boolean isUpdate = "UPDATE".equalsIgnoreCase(verb);
    if (!isDelete && !isUpdate) return null;

    // statements with more than one table are not counted
    if (util.getJoinPosition(clean) > -1) return null;
    if (util.getFromPosition(clean) > -1 && isUpdate) return null;
    if (util.getKeywordPosition("USING", clean) > -1) return null;

    char catalogSeparator = SqlUtil.getCatalogSeparator(con);
    TableAlias table = isDelete ? SqlUtil.getDeleteTable(clean, catalogSeparator, con) : SqlUtil.getUpdateTable(clean, catalogSeparator, con);
    if (table == null || StringUtil.isBlank(table.getObjectName())) return null;

    StringBuilder result = new StringBuilder("SELECT COUNT(*) FROM ").append(table.getObjectName());
    if (StringUtil.isNotBlank(table.getAlias())) result.append(' ').append(table.getAlias());

    int where = util.getWherePosition(clean);
    if (where > -1)
    {
      String condition = clean.substring(where);
      if (hasTrailingClause(util, condition)) return null;
      result.append(' ').append(condition);
    }
    else
    {
      // without WHERE the whole table is changed, but a clause behind the table (e.g. LIMIT) would change the count
      if (hasTrailingClause(util, clean)) return null;
    }
    return result.toString();
  }

  /**
   * A clause after the condition (ORDER BY, LIMIT, RETURNING...) means that the count would not be the number of
   * rows that are changed, or that the statement does not work as a SELECT.
   */
  private static boolean hasTrailingClause(SqlParsingUtil util, String sql)
  {
    for (String token : util.getTokens(sql))
    {
      // the lexer returns some keywords with more than one word as one token, e.g. "ORDER BY"
      String firstWord = token.strip().split("\\s+", 2)[0];
      if (TRAILING_CLAUSES.contains(firstWord.toUpperCase(Locale.ROOT))) return true;
    }
    return false;
  }

  /**
   * Runs the query that was created by {@link #buildCountSql(workbench.db.WbConnection, java.lang.String)}.
   *
   * @return the number of rows, null if it could not be found (error, or it took too long)
   */
  static Long countRows(WbConnection con, String countSql)
  {
    Statement stmt = null;
    ResultSet rs = null;
    try
    {
      stmt = con.createStatement();
      try
      {
        stmt.setQueryTimeout(Math.max(1, Settings.getInstance().getIntProperty(PROP_COUNT_TIMEOUT, DEFAULT_TIMEOUT)));
      }
      catch (Exception ex)
      {
        // not every driver supports a timeout
        LogMgr.logDebug(new CallerInfo(){}, "Could not set a timeout for the row count: " + ex.getMessage());
      }
      rs = stmt.executeQuery(countSql);
      if (rs.next()) return rs.getLong(1);
    }
    catch (Exception ex)
    {
      LogMgr.logDebug(new CallerInfo(){}, "Could not count the rows with: " + countSql, ex);
    }
    finally
    {
      JdbcUtils.closeAll(rs, stmt);
    }
    return null;
  }

  /**
   * Creates the text that is shown to the user in the confirmation.
   * <br/>
   * This talks to the database, it must not be called in the event dispatching thread.
   *
   * @return the text in the language of the user, or null if there is nothing to add
   */
  public static String describe(WbConnection con, String sql)
  {
    if (con == null || StringUtil.isBlank(sql)) return null;

    try
    {
      SqlParsingUtil util = SqlParsingUtil.getInstance(con);
      String verb = util.getSqlVerb(sql);
      if (verb == null) return null;

      if (isDestructive(con, sql))
      {
        return ResourceMgr.getFormattedString("MsgImpactDestructive", verb.toUpperCase(Locale.ROOT));
      }

      if (!Settings.getInstance().getBoolProperty(PROP_COUNT_ROWS, true)) return null;

      String countSql = buildCountSql(con, sql);
      if (countSql == null) return null;

      Long count = countRows(con, countSql);
      if (count == null) return null;

      boolean isDelete = "DELETE".equalsIgnoreCase(verb);
      String clean = SqlUtil.trimSemicolon(util.stripStartingComment(sql).strip()).strip();
      char catalogSeparator = SqlUtil.getCatalogSeparator(con);
      TableAlias table = isDelete ? SqlUtil.getDeleteTable(clean, catalogSeparator, con) : SqlUtil.getUpdateTable(clean, catalogSeparator, con);
      String name = table == null ? "" : table.getObjectName();

      return describeCount(isDelete, util.getWherePosition(clean) < 0, count, name);
    }
    catch (Exception ex)
    {
      // the information is only a help, it must never prevent the execution
      LogMgr.logDebug(new CallerInfo(){}, "Could not describe the impact of: " + sql, ex);
      return null;
    }
  }

  static String describeCount(boolean isDelete, boolean withoutWhere, long count, String table)
  {
    if (count == 0)
    {
      return ResourceMgr.getFormattedString("MsgImpactNoRows", table);
    }
    String key = "MsgImpact" + (isDelete ? "Delete" : "Update") + (withoutWhere ? "All" : "");
    return ResourceMgr.getFormattedString(key, count, table);
  }
}
