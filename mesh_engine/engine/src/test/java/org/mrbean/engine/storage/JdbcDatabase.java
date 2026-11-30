package org.mrbean.engine.storage;

import java.sql.*;
import java.nio.file.Path;
import java.util.*;

/** Real disk SQLite adapter for host contract tests, never shipped in the APK. */
public final class JdbcDatabase implements SqlDatabase {
    private final Connection connection;
    public JdbcDatabase(Path path) { this("jdbc:sqlite:"+path,"FULL"); }
    private JdbcDatabase(String url,String synchronous) {
        try { connection=DriverManager.getConnection(url); execute("PRAGMA foreign_keys=ON"); execute("PRAGMA synchronous="+synchronous); }
        catch(SQLException failure) { throw new IllegalStateException(failure); }
    }
    /** Same SQL and transactions, in memory: used only by the evaluation simulator for speed, never for durability claims. */
    public static JdbcDatabase memory() { return new JdbcDatabase("jdbc:sqlite::memory:","OFF"); }
    public void execute(String sql,Object...args) {
        try(PreparedStatement statement=prepare(sql,args)) { statement.executeUpdate(); }
        catch(SQLException failure) { throw new IllegalStateException(failure); }
    }
    public List<Object[]> query(String sql,Object...args) {
        try(PreparedStatement statement=prepare(sql,args); ResultSet rows=statement.executeQuery()) {
            List<Object[]> result=new ArrayList<>(); int columns=rows.getMetaData().getColumnCount();
            while(rows.next()) { Object[] row=new Object[columns]; for(int i=0;i<columns;i++) row[i]=rows.getObject(i+1); result.add(row); } return result;
        } catch(SQLException failure) { throw new IllegalStateException(failure); }
    }
    private PreparedStatement prepare(String sql,Object[] args) throws SQLException { PreparedStatement s=connection.prepareStatement(sql); for(int i=0;i<args.length;i++) s.setObject(i+1,args[i]); return s; }
    public void begin() { try { connection.setAutoCommit(false); } catch(SQLException e) { throw new IllegalStateException(e); } }
    public void commit() { try { connection.commit(); connection.setAutoCommit(true); } catch(SQLException e) { throw new IllegalStateException(e); } }
    public void rollback() { try { if(!connection.getAutoCommit()) { connection.rollback(); connection.setAutoCommit(true); } } catch(SQLException e) { throw new IllegalStateException(e); } }
    public void close() { try { connection.close(); } catch(SQLException e) { throw new IllegalStateException(e); } }
}
