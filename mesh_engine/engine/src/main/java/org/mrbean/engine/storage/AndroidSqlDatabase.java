package org.mrbean.engine.storage;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

/** Open and operate on the repository worker, never the Android main thread. */
public final class AndroidSqlDatabase implements SqlDatabase {
    private final SQLiteOpenHelper helper;
    private final SQLiteDatabase db;
    public AndroidSqlDatabase(Context context, String databaseName) {
        helper = new SQLiteOpenHelper(context.getApplicationContext(), databaseName, null, 1) {
            @Override public void onConfigure(SQLiteDatabase database) { database.setForeignKeyConstraintsEnabled(true); database.execSQL("PRAGMA synchronous=FULL"); }
            @Override public void onCreate(SQLiteDatabase database) { /* Shared schema created by RecordRepository. */ }
            @Override public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) { throw new IllegalStateException("UNSUPPORTED_SCHEMA_MIGRATION"); }
        };
        db = helper.getWritableDatabase();
    }
    @Override public void execute(String sql, Object... args) { db.execSQL(sql, args); }
    @Override public List<Object[]> query(String sql, Object... args) {
        String[] parameters = new String[args.length]; for (int i=0;i<args.length;i++) parameters[i]=String.valueOf(args[i]);
        List<Object[]> result = new ArrayList<>();
        try (Cursor cursor = db.rawQuery(sql, parameters)) {
            while (cursor.moveToNext()) {
                Object[] row = new Object[cursor.getColumnCount()];
                for (int i=0;i<row.length;i++) {
                    switch (cursor.getType(i)) {
                        case Cursor.FIELD_TYPE_INTEGER: row[i]=cursor.getLong(i); break;
                        case Cursor.FIELD_TYPE_BLOB: row[i]=cursor.getBlob(i); break;
                        case Cursor.FIELD_TYPE_NULL: row[i]=null; break;
                        default: row[i]=cursor.getString(i);
                    }
                }
                result.add(row);
            }
        }
        return result;
    }
    @Override public void begin() { db.beginTransaction(); }
    @Override public void commit() { try { db.setTransactionSuccessful(); } finally { db.endTransaction(); } }
    @Override public void rollback() { if (db.inTransaction()) db.endTransaction(); }
    @Override public void close() { helper.close(); }
}
