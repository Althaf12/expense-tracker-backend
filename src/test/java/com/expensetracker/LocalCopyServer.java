package com.expensetracker;

import ch.vorburger.mariadb4j.DB;
import org.springframework.boot.SpringApplication;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The backend with the local profile (so it accepts local auth's sign-in tokens) but on a throwaway
 * MariaDB loaded from a dump, for reviewing changes against a copy of real data without touching the
 * shared server. Mail goes nowhere.
 *
 * <p>Run with: {@code mvn spring-boot:test-run -Dspring-boot.run.main-class=com.expensetracker.LocalCopyServer
 * -Dspring-boot.run.jvmArguments="-Dexpense.dump=C:/path/to/dump.sql"}
 */
public class LocalCopyServer {

    public static void main(String[] args) throws Exception {
        String dump = System.getProperty("expense.dump");
        if (dump == null || !Files.isRegularFile(Path.of(dump))) {
            throw new IllegalArgumentException("Pass -Dexpense.dump=<path to a mysqldump of expense_tracker>");
        }
        DB db = TestDatabase.embedded();
        db.createDB("expense_copy");
        try (InputStream in = Files.newInputStream(Path.of(dump))) {
            db.source(in, "expense_copy");
        }
        // System properties outrank application-local.yml, which points at the shared server
        System.setProperty("spring.datasource.url", TestDatabase.url(db, "expense_copy"));
        System.setProperty("spring.datasource.username", "root");
        System.setProperty("spring.datasource.password", "");
        System.setProperty("spring.mail.host", "localhost");
        System.setProperty("spring.mail.port", "1");

        SpringApplication app = new SpringApplication(ExpenseTrackerApplication.class);
        app.setAdditionalProfiles("local");
        app.run(args);
    }
}
