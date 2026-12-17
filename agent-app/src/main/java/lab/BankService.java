package lab;

import java.sql.SQLException;
import java.util.Objects;

// The caller binds the synthetic customer before the model sees the prompt.
public record BankService(BankRepository repository, int customer) {
    public BankService {
        Objects.requireNonNull(repository);
        if (customer < 1) throw new IllegalArgumentException("Invalid customer");
    }

    public static BankService configured(int customer) {
        BankRepository bank = Boolean.getBoolean("bank.postgres")
                ? new JdbcBankRepository() : BankRepository.fixture();
        return new BankService(bank, customer);
    }

    public String execute(String tool) throws SQLException {
        return switch (tool) {
            case "getAccountBalance" -> repository.balance(customer);
            case "getTransactions" -> String.join("\n", repository.transactions(customer));
            default -> throw new IllegalArgumentException("Unsupported tool");
        };
    }
}
