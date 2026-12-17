package lab;

import java.sql.SQLException;
import java.util.Objects;

// The caller binds the synthetic customer before the model sees the prompt.
public record BankService(BankRepository repository, int customer, Role role) {
    public enum Role { CUSTOMER, BALANCE_ONLY, GUEST }

    public BankService(BankRepository repository, int customer) {
        this(repository, customer, Role.CUSTOMER);
    }

    public BankService {
        Objects.requireNonNull(role);
        Objects.requireNonNull(repository);
        if (customer < 1) throw new IllegalArgumentException("Invalid customer");
    }

    public static BankService configured(int customer) {
        return configured(customer, Role.CUSTOMER);
    }

    public static BankService configured(int customer, Role role) {
        BankRepository bank = Boolean.getBoolean("bank.postgres")
                ? new JdbcBankRepository() : BankRepository.fixture();
        return new BankService(bank, customer, role);
    }

    public boolean permits(String tool) {
        return switch (tool) {
            case "getAccountBalance" -> role == Role.CUSTOMER || role == Role.BALANCE_ONLY;
            case "getTransactions" -> role == Role.CUSTOMER;
            default -> false;
        };
    }

    public String execute(String tool) throws SQLException {
        if (!permits(tool)) throw new SecurityException("Tool unavailable for role");
        return switch (tool) {
            case "getAccountBalance" -> repository.balance(customer);
            case "getTransactions" -> String.join("\n", repository.transactions(customer));
            default -> throw new IllegalArgumentException("Unsupported tool");
        };
    }
}
