package com.example.studentapp.DAO;

import javax.naming.InitialContext;
import javax.naming.NamingException;
import javax.sql.DataSource;
import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class ConnectionPool {

    private static ConnectionPool pool = null;
    private static DataSource dataSource = null;

    private String jdbcUrl;
    private String dbUser;
    private String dbPassword;
    private boolean tableInitialized = false;

    private ConnectionPool() {
        String databaseUrl = System.getenv("DATABASE_URL");
        String envDbUrl = System.getenv("DB_URL");

        if (databaseUrl != null && !databaseUrl.isBlank()) {
            initFromDatabaseUrl(databaseUrl.trim());
        } else if (envDbUrl != null && !envDbUrl.isBlank()) {
            this.jdbcUrl = envDbUrl.trim();
            this.dbUser = System.getenv("DB_USER");
            this.dbPassword = System.getenv("DB_PASSWORD");
            loadPostgresDriver();
        } else {
            try {
                InitialContext ic = new InitialContext();
                dataSource = (DataSource) ic.lookup("java:/comp/env/jdbc/murach");
            } catch (NamingException e) {
                e.printStackTrace();
            }
        }
    }

    private void initFromDatabaseUrl(String databaseUrl) {
        try {
            loadPostgresDriver();
            URI uri = URI.create(databaseUrl);
            String userInfo = uri.getUserInfo();
            if (userInfo != null && userInfo.contains(":")) {
                String[] parts = userInfo.split(":", 2);
                this.dbUser = parts[0];
                this.dbPassword = parts[1];
            }
            int port = uri.getPort() > 0 ? uri.getPort() : 5432;
            String query = uri.getQuery();
            String base = "jdbc:postgresql://" + uri.getHost() + ":" + port + uri.getPath();
            if (query != null && !query.isBlank()) {
                this.jdbcUrl = query.contains("sslmode=") ? base + "?" + query : base + "?" + query + "&sslmode=prefer";
            } else {
                this.jdbcUrl = base + "?sslmode=prefer";
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void loadPostgresDriver() {
        try {
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException e) {
            e.printStackTrace();
        }
    }

    public static synchronized ConnectionPool getInstance() {
        if (pool == null) {
            pool = new ConnectionPool();
        }
        return pool;
    }

    public Connection getConnection() {
        try {
            Connection conn;
            if (jdbcUrl != null) {
                conn = DriverManager.getConnection(jdbcUrl, dbUser, dbPassword);
            } else if (dataSource != null) {
                conn = dataSource.getConnection();
            } else {
                throw new IllegalStateException(
                        "Database is not configured. Set DATABASE_URL (Render) or META-INF/context.xml (Tomcat).");
            }
            ensureUsersTable(conn);
            return conn;
        } catch (SQLException e) {
            e.printStackTrace();
            throw new RuntimeException("Database connection failed: " + e.getMessage(), e);
        }
    }

    private synchronized void ensureUsersTable(Connection conn) {
        if (tableInitialized || conn == null) {
            return;
        }
        String sql = "CREATE TABLE IF NOT EXISTS email_list ("
                + "email VARCHAR(255) PRIMARY KEY, "
                + "firstname VARCHAR(100) NOT NULL, "
                + "lastname VARCHAR(100) NOT NULL)";
        try (Statement st = conn.createStatement()) {
            st.execute(sql);
            tableInitialized = true;
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public void freeConnection(Connection c) {
        try {
            if (c != null) {
                c.close();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }
}
