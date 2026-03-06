import javax.swing.*;
import java.awt.event.ActionEvent;
import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

enum TransactionType {
    DEPOSIT, WITHDRAW
}

class Transaction {
    public final TransactionType type;
    public BigDecimal amount;      // changed to non-final so we can edit
    public String category;

    public Transaction(TransactionType type, BigDecimal amount, String category) {
        this.type = type;
        this.amount = amount;
        this.category = (category != null && !category.trim().isEmpty()) ? category.trim() : "Uncategorized";
    }

    public String toCsvLine() {
        return String.format("%s,%s,%s",
                type.name().toLowerCase(),
                amount.setScale(2, RoundingMode.HALF_UP),
                category.replace(",", ""));
    }

    @Override
    public String toString() {
        return String.format("%-10s $%10.2f  %s", type, amount, category);
    }
}

class Checkbook {
    private BigDecimal balance = BigDecimal.ZERO;
    private final List<Transaction> transactions = new ArrayList<>();
    private final File file;

    public Checkbook(String filename) {
        this.file = new File(filename);
        loadTransactions();
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public List<Transaction> getTransactions() {
        return new ArrayList<>(transactions); // defensive copy
    }

    private void loadTransactions() {
        if (!file.exists()) return;

        transactions.clear();
        balance = BigDecimal.ZERO;

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(",", -1);
                if (parts.length < 2) continue;

                BigDecimal amt;
                try {
                    amt = new BigDecimal(parts[1].trim());
                } catch (NumberFormatException e) {
                    continue;
                }

                String cat = (parts.length >= 3) ? parts[2].trim() : "";

                if ("deposit".equalsIgnoreCase(parts[0].trim())) {
                    balance = balance.add(amt);
                    transactions.add(new Transaction(TransactionType.DEPOSIT, amt, cat));
                } else if ("withdraw".equalsIgnoreCase(parts[0].trim())) {
                    balance = balance.subtract(amt);
                    transactions.add(new Transaction(TransactionType.WITHDRAW, amt, cat));
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void saveAllTransactions() {
        try (FileWriter writer = new FileWriter(file, false)) {  // overwrite
            for (Transaction t : transactions) {
                writer.write(t.toCsvLine());
                writer.write(System.lineSeparator());
            }
        } catch (IOException e) {
            e.printStackTrace();
            JOptionPane.showMessageDialog(null, "Error saving transactions:\n" + e.getMessage());
        }
        // Reload to ensure consistency (recalculates balance)
        loadTransactions();
    }

    public void deposit(BigDecimal amount, String category) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("Invalid deposit amount");

        Transaction t = new Transaction(TransactionType.DEPOSIT, amount, category);
        transactions.add(t);
        balance = balance.add(amount);
        saveAllTransactions();  // now we always save all
    }

    public void withdraw(BigDecimal amount, String category) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0)
            throw new IllegalArgumentException("Invalid withdrawal amount");
        if (amount.compareTo(balance) > 0)
            throw new IllegalArgumentException("Insufficient funds");

        Transaction t = new Transaction(TransactionType.WITHDRAW, amount, category);
        transactions.add(t);
        balance = balance.subtract(amount);
        saveAllTransactions();
    }

    // New: replace transaction at index (used by edit)
    public void updateTransaction(int index, BigDecimal newAmount, String newCategory) {
        if (index < 0 || index >= transactions.size()) {
            throw new IllegalArgumentException("Invalid transaction index");
        }

        Transaction t = transactions.get(index);
        BigDecimal oldAmount = t.amount;

        // Adjust balance
        if (t.type == TransactionType.DEPOSIT) {
            balance = balance.subtract(oldAmount).add(newAmount);
        } else {
            balance = balance.add(oldAmount).subtract(newAmount);
        }

        // Update fields
        t.amount = newAmount;
        t.category = (newCategory != null && !newCategory.trim().isEmpty()) ? newCategory.trim() : "Uncategorized";

        saveAllTransactions();
    }
}

public class CheckbookApp extends JFrame {

    private final Checkbook checkbook;
    private final JLabel balanceLabel;

    public CheckbookApp() {
        super("Checkbook Balancer");

        checkbook = new Checkbook("checkbook.csv");

        setSize(340, 280);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);
        setLayout(null);

        balanceLabel = new JLabel();
        balanceLabel.setBounds(20, 20, 300, 20);
        add(balanceLabel);

        JButton depositBtn = new JButton("Deposit");
        depositBtn.setBounds(20, 60, 280, 30);
        depositBtn.addActionListener(e -> showAmountDialog(true));
        add(depositBtn);

        JButton withdrawBtn = new JButton("Withdraw");
        withdrawBtn.setBounds(20, 100, 280, 30);
        withdrawBtn.addActionListener(e -> showAmountDialog(false));
        add(withdrawBtn);

        JButton editBtn = new JButton("Edit Transaction");
        editBtn.setBounds(20, 140, 280, 30);
        editBtn.addActionListener(e -> showEditDialog());
        add(editBtn);

        JButton historyBtn = new JButton("History");
        historyBtn.setBounds(20, 180, 280, 30);
        historyBtn.addActionListener(e -> showHistory());
        add(historyBtn);

        JButton exitBtn = new JButton("Exit");
        exitBtn.setBounds(20, 220, 280, 30);
        exitBtn.addActionListener(e -> System.exit(0));
        add(exitBtn);

        updateBalance();
    }

    private void showAmountDialog(boolean isDeposit) {
        String amountStr = JOptionPane.showInputDialog(this,
                isDeposit ? "Deposit amount:" : "Withdraw amount:");

        if (amountStr == null || amountStr.trim().isEmpty()) return;

        BigDecimal amount;
        try {
            amount = new BigDecimal(amountStr.trim());
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Invalid amount format");
            return;
        }

        String category = JOptionPane.showInputDialog(this,
                "Category (e.g. Salary, Groceries, Rent):");

        if (category == null) category = "";

        try {
            if (isDeposit) {
                checkbook.deposit(amount, category);
            } else {
                checkbook.withdraw(amount, category);
            }
            updateBalance();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
    }

    private void showEditDialog() {
        List<Transaction> txs = checkbook.getTransactions();
        if (txs.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No transactions to edit.");
            return;
        }

        // Build display strings for selection
        String[] options = new String[txs.size()];
        for (int i = 0; i < txs.size(); i++) {
            options[i] = String.format("#%d  %s", i + 1, txs.get(i));
        }

        String choice = (String) JOptionPane.showInputDialog(
                this,
                "Select transaction to edit:",
                "Edit Transaction",
                JOptionPane.QUESTION_MESSAGE,
                null,
                options,
                options[0]
        );

        if (choice == null) return;

        // Find index from selected string (rough but works)
        int index = -1;
        for (int i = 0; i < options.length; i++) {
            if (options[i].equals(choice)) {
                index = i;
                break;
            }
        }
        if (index == -1) return;

        Transaction t = txs.get(index);

        // Ask for new amount
        String newAmtStr = JOptionPane.showInputDialog(this,
                "New amount (was " + t.amount + "):", t.amount.toString());

        if (newAmtStr == null) return;

        BigDecimal newAmount;
        try {
            newAmount = new BigDecimal(newAmtStr.trim());
            if (newAmount.compareTo(BigDecimal.ZERO) <= 0) {
                JOptionPane.showMessageDialog(this, "Amount must be positive.");
                return;
            }
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Invalid amount.");
            return;
        }

        // Ask for new category
        String newCat = JOptionPane.showInputDialog(this,
                "New category (was " + t.category + "):", t.category);

        if (newCat == null) newCat = t.category;

        try {
            checkbook.updateTransaction(index, newAmount, newCat);
            updateBalance();
            JOptionPane.showMessageDialog(this, "Transaction updated.");
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Update failed: " + ex.getMessage());
        }
    }

    private void showHistory() {
        List<Transaction> txs = checkbook.getTransactions();
        if (txs.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No transactions recorded yet.");
            return;
        }

        StringBuilder sb = new StringBuilder("Transaction History:\n\n");
        sb.append(String.format("%-10s %12s   %s\n", "Type", "Amount", "Category"));
        sb.append("--------------------------------------------\n");

        for (Transaction t : txs) {
            sb.append(t).append("\n");
        }

        JOptionPane.showMessageDialog(this, sb.toString());
    }

    private void updateBalance() {
        balanceLabel.setText(String.format("Current Balance: $%10.2f", checkbook.getBalance()));
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            CheckbookApp app = new CheckbookApp();
            app.setVisible(true);
        });
    }
}