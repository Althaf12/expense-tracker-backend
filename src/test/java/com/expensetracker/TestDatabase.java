package com.expensetracker;

import ch.vorburger.exec.ManagedProcessException;
import ch.vorburger.mariadb4j.DB;
import ch.vorburger.mariadb4j.DBConfigurationBuilder;

/** A throwaway MariaDB (10.11, as in production), never the shared server. Flyway creates the tables. */
public final class TestDatabase {

    private TestDatabase() {}

    public static DB embedded() {
        try {
            DB db = DB.newEmbeddedDB(DBConfigurationBuilder.newBuilder().setPort(0).build());
            db.start();
            return db;
        } catch (ManagedProcessException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static String url(DB db, String name) {
        return "jdbc:mysql://localhost:" + db.getConfiguration().getPort() + "/" + name
                + "?useSSL=false&allowPublicKeyRetrieval=true";
    }

    /** A new empty database; returns its JDBC URL. */
    public static String start() {
        DB db = embedded();
        try {
            db.createDB("expense_test");
        } catch (ManagedProcessException ex) {
            throw new IllegalStateException(ex);
        }
        return url(db, "expense_test");
    }
}
