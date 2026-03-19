package example.com;

import java.time.LocalDateTime;

public class User {
    private final int id;
    private final String fullName;
    private final String phone;
    private final String passwordHash;
    private final UserRole role;
    private final LocalDateTime createdAt;
    private final LocalDateTime passwordChangedAt;
    private final boolean blockedPermanent;
    private final LocalDateTime blockedUntil;

    public User(
            int id,
            String fullName,
            String phone,
            String passwordHash,
            UserRole role,
            LocalDateTime createdAt,
            LocalDateTime passwordChangedAt,
            boolean blockedPermanent,
            LocalDateTime blockedUntil
    ) {
        this.id = id;
        this.fullName = fullName;
        this.phone = phone;
        this.passwordHash = passwordHash;
        this.role = role;
        this.createdAt = createdAt;
        this.passwordChangedAt = passwordChangedAt;
        this.blockedPermanent = blockedPermanent;
        this.blockedUntil = blockedUntil;
    }

    public int getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPhone() {
        return phone;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public UserRole getRole() {
        return role;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getPasswordChangedAt() {
        return passwordChangedAt;
    }

    public boolean isBlockedPermanent() {
        return blockedPermanent;
    }

    public LocalDateTime getBlockedUntil() {
        return blockedUntil;
    }
}
