package com.example.demo.migration;

import org.flywaydb.core.Flyway;

/** Spring 서버를 띄우지 않는 Flyway 전용 실행 프로그램. API 프로세스에 특권 비밀번호를 주지 않는다. */
public final class MigrationMain {
    public static void main(String[] args) {
        String host = required("MYSQL_HOST");
        String port = required("MYSQL_PORT");
        String database = required("MYSQL_DATABASE");
        if (!database.matches("[A-Za-z0-9_]+") || !port.matches("[0-9]+")) throw new IllegalArgumentException("Invalid database configuration");
        var flyway = Flyway.configure().dataSource(
                "jdbc:mysql://" + host + ":" + port + "/" + database + "?characterEncoding=UTF-8",
                required("MIGRATION_DB_USER"), required("MIGRATION_DB_PASSWORD"))
                .locations("classpath:db/migration").cleanDisabled(true).load();
        if (args.length == 1 && args[0].equals("validate")) flyway.validate();
        else if (args.length == 0) flyway.migrate();
        else throw new IllegalArgumentException("Only migrate(default) or validate is supported");
    }
    private static String required(String name) {
        var value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing " + name);
        return value;
    }
}
