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

import java.sql.Statement;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import workbench.TestUtil;
import workbench.WbTestCase;
import workbench.interfaces.ExecutionController;

import workbench.db.ConnectionMgr;
import workbench.db.JdbcUtils;
import workbench.db.WbConnection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class StatementImpactTest
  extends WbTestCase
{
  public StatementImpactTest()
  {
    super("StatementImpactTest");
  }

  @Test
  public void testDestructiveStatements()
  {
    assertTrue(StatementImpact.isDestructive(null, "drop table person"));
    assertTrue(StatementImpact.isDestructive(null, "DROP VIEW v_person;"));
    assertTrue(StatementImpact.isDestructive(null, "truncate table person"));
    assertTrue(StatementImpact.isDestructive(null, "alter table person add column x integer"));
    assertTrue(StatementImpact.isDestructive(null, "-- remove it\ndrop table person"));
    assertTrue(StatementImpact.isDestructive(null, "/* comment */ TRUNCATE person"));

    assertFalse(StatementImpact.isDestructive(null, "select * from person"));
    assertFalse(StatementImpact.isDestructive(null, "insert into person values (1)"));
    assertFalse(StatementImpact.isDestructive(null, "update person set x = 1"));
    assertFalse(StatementImpact.isDestructive(null, "delete from person"));
    assertFalse(StatementImpact.isDestructive(null, "create table x (id integer)"));
    assertFalse(StatementImpact.isDestructive(null, "commit"));
    assertFalse(StatementImpact.isDestructive(null, "alter session set nls_date_format = 'YYYY'"));
    assertFalse(StatementImpact.isDestructive(null, "ALTER SYSTEM FLUSH SHARED_POOL"));
    assertFalse(StatementImpact.isDestructive(null, ""));
    assertFalse(StatementImpact.isDestructive(null, null));
  }

  @Test
  public void testCountSql()
  {
    assertEquals("SELECT COUNT(*) FROM person where id = 1", normalize(StatementImpact.buildCountSql(null, "delete from person where id = 1")));
    assertEquals("SELECT COUNT(*) FROM person where id > 3", normalize(StatementImpact.buildCountSql(null, "update person set name = 'x', city = 'y' where id > 3;")));
    assertEquals("SELECT COUNT(*) FROM person p where p.id = 1", normalize(StatementImpact.buildCountSql(null, "delete from person p where p.id = 1")));
    assertEquals("SELECT COUNT(*) FROM person", normalize(StatementImpact.buildCountSql(null, "delete from person")));
    assertEquals("SELECT COUNT(*) FROM person", normalize(StatementImpact.buildCountSql(null, "UPDATE person SET active = 0")));
    assertEquals("SELECT COUNT(*) FROM person where id in (select pid from other where x = 1)",
                 normalize(StatementImpact.buildCountSql(null, "delete from person where id in (select pid from other where x = 1)")));
    assertEquals("SELECT COUNT(*) FROM person where id = 1", normalize(StatementImpact.buildCountSql(null, "-- remove it\ndelete from person where id = 1")));
    assertEquals("SELECT COUNT(*) FROM s.person where id = 1", normalize(StatementImpact.buildCountSql(null, "delete from s.person where id = 1")));
  }

  /** The table name may be returned in upper case, which is the same for the database if it is not quoted */
  private String normalize(String sql)
  {
    if (sql == null) return null;
    return sql.replaceAll("(?i)select count\\(\\*\\) from", "SELECT COUNT(*) FROM").replaceAll("\\s+", " ").replace("PERSON", "person").replace("S.person", "s.person");
  }

  @Test
  public void testStatementsThatAreNotCounted()
  {
    // not an UPDATE or DELETE
    assertNull(StatementImpact.buildCountSql(null, "select * from person"));
    assertNull(StatementImpact.buildCountSql(null, "insert into person values (1)"));
    assertNull(StatementImpact.buildCountSql(null, "drop table person"));
    assertNull(StatementImpact.buildCountSql(null, ""));
    assertNull(StatementImpact.buildCountSql(null, null));

    // the count would not be the number of rows that are changed, or it is not a valid query
    assertNull(StatementImpact.buildCountSql(null, "delete from person where id > 1 order by id"));
    assertNull(StatementImpact.buildCountSql(null, "delete from person where id > 1 limit 10"));
    assertNull(StatementImpact.buildCountSql(null, "update person set x = 1 where id = 1 returning id"));
    assertNull(StatementImpact.buildCountSql(null, "delete from person where id in (select id from other order by id)"));

    // more than one table
    assertNull(StatementImpact.buildCountSql(null, "update person set x = o.x from other o where o.id = person.id"));
    assertNull(StatementImpact.buildCountSql(null, "delete from person using other where other.id = person.id"));
    assertNull(StatementImpact.buildCountSql(null, "delete p from person p join other o on o.id = p.id"));

    // statements with a CTE
    assertNull(StatementImpact.buildCountSql(null, "with x as (select 1) delete from person"));
  }

  @Test
  public void testDescribeCount()
  {
    String delete = StatementImpact.describeCount(true, false, 5, "person");
    assertTrue(delete.contains("DELETE"), delete);
    assertTrue(delete.contains("5"), delete);
    assertTrue(delete.contains("person"), delete);
    assertFalse(delete.contains("WHERE"), delete);

    String update = StatementImpact.describeCount(false, false, 7, "person");
    assertTrue(update.contains("UPDATE"), update);
    assertTrue(update.contains("7"), update);

    String deleteAll = StatementImpact.describeCount(true, true, 5, "person");
    assertTrue(deleteAll.contains("WHERE"), "the missing WHERE clause must be mentioned: " + deleteAll);
    assertTrue(deleteAll.contains("ALL"), deleteAll);

    String updateAll = StatementImpact.describeCount(false, true, 5, "person");
    assertTrue(updateAll.contains("WHERE"), updateAll);

    String none = StatementImpact.describeCount(true, false, 0, "person");
    assertTrue(none.contains("person"), none);
    assertFalse(none.contains("DELETE"), none);
  }

  @Test
  public void testDescribeWithDatabase()
    throws Exception
  {
    try
    {
      TestUtil util = getTestUtil();
      util.prepareEnvironment();
      WbConnection con = util.getConnection("impactTest");
      Statement stmt = con.createStatement();
      stmt.execute("create table person (id integer primary key, name varchar(50))");
      for (int i = 1; i <= 5; i++)
      {
        stmt.execute("insert into person values (" + i + ", 'name" + i + "')");
      }
      con.commit();
      JdbcUtils.closeStatement(stmt);

      String text = StatementImpact.describe(con, "delete from person where id > 2");
      assertNotNull(text);
      assertTrue(text.contains("3"), text);
      assertTrue(text.toLowerCase().contains("person"), text);

      text = StatementImpact.describe(con, "update person set name = 'x' where id <= 2;");
      assertNotNull(text);
      assertTrue(text.contains("2"), text);
      assertTrue(text.contains("UPDATE"), text);

      text = StatementImpact.describe(con, "delete from person");
      assertNotNull(text);
      assertTrue(text.contains("5"), text);
      assertTrue(text.contains("WHERE"), "a DELETE without WHERE is reported: " + text);

      text = StatementImpact.describe(con, "delete from person where id = 99");
      assertNotNull(text);
      assertFalse(text.contains("DELETE"), text);

      text = StatementImpact.describe(con, "drop table person");
      assertNotNull(text);
      assertTrue(text.contains("DROP"), text);

      // nothing to tell
      assertNull(StatementImpact.describe(con, "select * from person"));
      assertNull(StatementImpact.describe(con, "insert into person values (10, 'x')"));
      assertNull(StatementImpact.describe(con, "delete from person where id = 1 order by id"));
      assertNull(StatementImpact.describe(con, "delete from table_that_does_not_exist where id = 1"), "an error must not prevent the execution");

      // the statement was not executed
      stmt = con.createStatement();
      var rs = stmt.executeQuery("select count(*) from person");
      rs.next();
      assertEquals(5, rs.getInt(1));
      JdbcUtils.closeAll(rs, stmt);

      // the counting can be switched off
      workbench.resource.Settings.getInstance().setProperty(StatementImpact.PROP_COUNT_ROWS, false);
      try
      {
        assertNull(StatementImpact.describe(con, "delete from person where id > 2"));
        assertNotNull(StatementImpact.describe(con, "drop table person"), "the warning for DROP does not need a query");
      }
      finally
      {
        workbench.resource.Settings.getInstance().removeProperty(StatementImpact.PROP_COUNT_ROWS);
      }
    }
    finally
    {
      ConnectionMgr.getInstance().disconnectAll();
    }
  }

  private static class RecordingController
    implements ExecutionController
  {
    int asked = 0;
    final AtomicReference<String> impact = new AtomicReference<>();
    boolean answer = true;

    @Override
    public boolean confirmStatementExecution(String command)
    {
      asked++;
      return answer;
    }

    @Override
    public boolean confirmStatementExecution(String command, Supplier<String> impactText)
    {
      asked++;
      impact.set(impactText == null ? null : impactText.get());
      return answer;
    }

    @Override
    public boolean confirmExecution(String prompt, String yesText, String noText)
    {
      return true;
    }

    @Override
    public String getPassword(String title, String prompt)
    {
      return null;
    }

    @Override
    public String getInput(String prompt)
    {
      return null;
    }
  }

  @Test
  public void testConfirmationInTheStatementRunner()
    throws Exception
  {
    try
    {
      TestUtil util = getTestUtil();
      util.prepareEnvironment();
      WbConnection con = util.getConnection("impactRunnerTest");
      StatementRunner runner = new StatementRunner();
      runner.setBaseDir(util.getBaseDir());
      runner.setConnection(con);
      assertTrue(runner.runStatement("create table person (id integer primary key, name varchar(50))").isSuccess());
      assertTrue(runner.runStatement("insert into person values (1, 'a')").isSuccess());
      assertTrue(runner.runStatement("insert into person values (2, 'b')").isSuccess());
      runner.runStatement("commit");

      RecordingController controller = new RecordingController();
      runner.setExecutionController(controller);

      // by default nothing is asked
      con.getProfile().setConfirmDestructive(false);
      assertTrue(runner.runStatement("create table other (id integer)").isSuccess());
      assertEquals(0, controller.asked);

      // DROP, TRUNCATE and ALTER are asked, but an INSERT is not
      con.getProfile().setConfirmDestructive(true);
      assertTrue(runner.runStatement("insert into other values (1)").isSuccess());
      assertTrue(runner.runStatement("select * from other").isSuccess());
      assertEquals(0, controller.asked, "only the destructive statements are confirmed");

      controller.answer = false;
      StatementRunnerResult result = runner.runStatement("drop table other");
      assertEquals(1, controller.asked);
      assertTrue(result.hasWarning(), "the statement was cancelled");
      assertNotNull(controller.impact.get());
      assertTrue(controller.impact.get().contains("DROP"), controller.impact.get());
      assertTrue(new workbench.db.DbObjectFinder(con).tableExists(new workbench.db.TableIdentifier("other")), "the table must still exist");

      controller.answer = true;
      assertTrue(runner.runStatement("drop table other").isSuccess());
      assertEquals(2, controller.asked);
      assertFalse(new workbench.db.DbObjectFinder(con).tableExists(new workbench.db.TableIdentifier("other")));

      // a DELETE without WHERE is asked if the profile wants that, and the number of rows is told
      con.getProfile().setConfirmDestructive(false);
      con.getProfile().setPreventDMLWithoutWhere(true);
      controller.asked = 0;
      controller.answer = false;
      runner.runStatement("delete from person");
      assertEquals(1, controller.asked);
      assertTrue(controller.impact.get().contains("2"), controller.impact.get());
      assertTrue(controller.impact.get().contains("WHERE"), controller.impact.get());

      // with a WHERE nothing is asked
      controller.asked = 0;
      assertTrue(runner.runStatement("delete from person where id = 1").isSuccess());
      assertEquals(0, controller.asked);
    }
    finally
    {
      ConnectionMgr.getInstance().disconnectAll();
    }
  }
}
