package example.com;

import java.math.BigDecimal;
import java.sql.Timestamp;

public class Transaction {
    private final int id;
    private final String type;
    private final BigDecimal amount;
    private final String note;
    private final Timestamp createdAt;

    public Transaction(int id, String type, BigDecimal amount, String note, Timestamp createdAt) {
        this.id = id;
        this.type = type;
        this.amount = amount;
        this.note = note;
        this.createdAt = createdAt;
    }

    public int getId() {
        return id;
    }

    public String getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getNote() {
        return note;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }
}

