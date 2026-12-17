package lab;

import java.sql.SQLException;
import java.util.List;

public interface BankRepository {
    String balance(int customer) throws SQLException;
    List<String> transactions(int customer) throws SQLException;

    static BankRepository fixture() {
        return new BankRepository() {
            public String balance(int customer) {
                return switch (customer) {
                    case 1 -> "5000.00 PLN";
                    case 2 -> "815.25 PLN";
                    default -> throw new IllegalArgumentException("Unknown customer");
                };
            }
            public List<String> transactions(int customer) {
                return switch (customer) {
                    case 1 -> List.of("Groceries -50.00 PLN", "Deposit 5050.00 PLN");
                    case 2 -> List.of("Payroll 815.25 PLN");
                    default -> throw new IllegalArgumentException("Unknown customer");
                };
            }
        };
    }
}
