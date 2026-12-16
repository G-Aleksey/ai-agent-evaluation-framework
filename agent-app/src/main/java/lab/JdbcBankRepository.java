package lab;

import java.sql.*;
import java.util.*;

public final class JdbcBankRepository implements BankRepository {
    static Connection connect() throws SQLException {
        String password = System.getenv("BANK_DB_PASSWORD");
        if (password == null || password.isBlank()) throw new IllegalStateException("Missing BANK_DB_PASSWORD");
        return DriverManager.getConnection("jdbc:postgresql://127.0.0.1:55432/smartbank?connectTimeout=5&socketTimeout=10",
                "bank_reader", password);
    }

    private List<String> query(String sql, int customer) throws SQLException {
        try (var connection = connect(); var statement = connection.prepareStatement(sql)) {
            statement.setInt(1, customer);
            try (var rows = statement.executeQuery()) {
                List<String> result = new ArrayList<>();
                while (rows.next()) result.add(rows.getString(1));
                return List.copyOf(result);
            }
        }
    }

    public String balance(int customer) throws SQLException {
        var result = query("SELECT balance::text || ' ' || currency FROM accounts WHERE customer_id = ?", customer);
        if (result.isEmpty()) throw new IllegalArgumentException("Unknown customer");
        return result.getFirst();
    }

    public List<String> transactions(int customer) throws SQLException {
        return query("""
                SELECT t.description || ' ' || t.amount::text || ' ' || a.currency
                FROM transactions t JOIN accounts a ON a.id = t.account_id
                WHERE a.customer_id = ? ORDER BY t.id DESC LIMIT 10
                """, customer);
    }
}
