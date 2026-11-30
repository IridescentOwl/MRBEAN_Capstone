package org.mrbean.engine.storage;

import java.util.List;

/** Android SQLite and JVM SQLite adapters execute the same schema and repository SQL. */
public interface SqlDatabase extends AutoCloseable {
    void execute(String sql, Object... args);
    List<Object[]> query(String sql, Object... args);
    void begin();
    void commit();
    void rollback();
    @Override void close();
}
