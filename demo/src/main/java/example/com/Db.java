package example.com;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public class Db {
    private static final String DEFAULT_URL = "jdbc:postgresql://localhost:5432/Astudio";
    private static final String DEFAULT_USER = "postgres";
    private static final String DEFAULT_PASSWORD = "";
    private static final String DEFAULT_ADMIN_PHONE = "admin";
    private static final String DEFAULT_ADMIN_PASSWORD = "change_me_admin";
    private static final String DEFAULT_MANAGER_PHONE = "manager";
    private static final String DEFAULT_MANAGER_PASSWORD = "change_me_manager";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter BLOCK_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final DateTimeFormatter BACKUP_FILE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS");
    private static final int BACKUP_KEEP_FILES = 20;
    private static final String BACKUP_DIR_ENV = "ASTUDIO_BACKUP_DIR";
    private static final Path DEFAULT_BACKUP_DIR = Path.of(System.getProperty("user.home"), ".astudio", "backups");
    private static final List<String> BACKUP_TABLE_ORDER = List.of(
            "users",
            "appointments",
            "products",
            "service_prices",
            "transactions",
            "password_resets"
    );

    private final String url;
    private final String user;
    private final String password;
    private final Path backupDir;

    public Db() {
        this.url = System.getenv().getOrDefault("ASTUDIO_DB_URL", DEFAULT_URL);
        this.user = System.getenv().getOrDefault("ASTUDIO_DB_USER", DEFAULT_USER);
        this.password = System.getenv().getOrDefault("ASTUDIO_DB_PASSWORD", DEFAULT_PASSWORD);
        String configuredBackupDir = System.getenv(BACKUP_DIR_ENV);
        this.backupDir = (configuredBackupDir == null || configuredBackupDir.isBlank())
                ? DEFAULT_BACKUP_DIR
                : Path.of(configuredBackupDir.trim());
    }

    public void init() {
        try (Connection conn = connect(); Statement st = conn.createStatement()) {
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS users (
                        id SERIAL PRIMARY KEY,
                        full_name VARCHAR(120) NOT NULL,
                        phone VARCHAR(40) UNIQUE NOT NULL,
                        password_hash VARCHAR(128) NOT NULL,
                        role VARCHAR(20) NOT NULL,
                        security_question VARCHAR(240),
                        security_answer_hash VARCHAR(128),
                        created_at TIMESTAMP NOT NULL DEFAULT now(),
                        password_changed_at TIMESTAMP NOT NULL DEFAULT now(),
                        blocked_permanent BOOLEAN NOT NULL DEFAULT FALSE,
                        blocked_until TIMESTAMP NULL,
                        last_password_reset_sent_at TIMESTAMP NULL
                    )
                    """);
            st.executeUpdate("ALTER TABLE users ADD COLUMN IF NOT EXISTS security_question VARCHAR(240)");
            st.executeUpdate("ALTER TABLE users ADD COLUMN IF NOT EXISTS security_answer_hash VARCHAR(128)");
            st.executeUpdate("ALTER TABLE users ADD COLUMN IF NOT EXISTS created_at TIMESTAMP NOT NULL DEFAULT now()");
            st.executeUpdate("ALTER TABLE users ADD COLUMN IF NOT EXISTS password_changed_at TIMESTAMP NOT NULL DEFAULT now()");
            st.executeUpdate("ALTER TABLE users ADD COLUMN IF NOT EXISTS blocked_permanent BOOLEAN NOT NULL DEFAULT FALSE");
            st.executeUpdate("ALTER TABLE users ADD COLUMN IF NOT EXISTS blocked_until TIMESTAMP NULL");
            st.executeUpdate("ALTER TABLE users ADD COLUMN IF NOT EXISTS last_password_reset_sent_at TIMESTAMP NULL");

            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS appointments (
                        id SERIAL PRIMARY KEY,
                        user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                        service VARCHAR(120) NOT NULL,
                        date DATE NOT NULL,
                        time VARCHAR(20) NOT NULL,
                        status VARCHAR(20) NOT NULL,
                        created_at TIMESTAMP NOT NULL DEFAULT now(),
                        income_added BOOLEAN NOT NULL DEFAULT FALSE
                    )
                    """);
            st.executeUpdate("ALTER TABLE appointments ADD COLUMN IF NOT EXISTS created_at TIMESTAMP NOT NULL DEFAULT now()");
            st.executeUpdate("ALTER TABLE appointments ADD COLUMN IF NOT EXISTS income_added BOOLEAN NOT NULL DEFAULT FALSE");

            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS products (
                        id SERIAL PRIMARY KEY,
                        name VARCHAR(120) UNIQUE NOT NULL,
                        quantity INT NOT NULL
                    )
                    """);
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS service_prices (
                        id SERIAL PRIMARY KEY,
                        service_name VARCHAR(180) UNIQUE NOT NULL,
                        price NUMERIC(12,2) NOT NULL,
                        created_at TIMESTAMP NOT NULL DEFAULT now()
                    )
                    """);
            st.executeUpdate("ALTER TABLE service_prices ADD COLUMN IF NOT EXISTS created_at TIMESTAMP NOT NULL DEFAULT now()");
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS transactions (
                        id SERIAL PRIMARY KEY,
                        type VARCHAR(20) NOT NULL,
                        amount NUMERIC(12,2) NOT NULL,
                        note VARCHAR(240),
                        created_at TIMESTAMP NOT NULL DEFAULT now()
                    )
                    """);
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS password_resets (
                        id SERIAL PRIMARY KEY,
                        user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                        token_hash VARCHAR(128) NOT NULL,
                        expires_at TIMESTAMP NOT NULL,
                        used BOOLEAN NOT NULL DEFAULT FALSE,
                        created_at TIMESTAMP NOT NULL DEFAULT now()
                    )
                    """);
            restoreFromLatestBackupIfDatabaseEmpty(conn);
        } catch (SQLException e) {
            throw new IllegalStateException("DB init failed", e);
        }

        ensureUser(
                "Администратор",
                System.getenv().getOrDefault("ASTUDIO_ADMIN_PHONE", DEFAULT_ADMIN_PHONE),
                System.getenv().getOrDefault("ASTUDIO_ADMIN_PASSWORD", DEFAULT_ADMIN_PASSWORD),
                UserRole.ADMIN,
                null,
                null
        );
        ensureUser(
                "Менеджер",
                System.getenv().getOrDefault("ASTUDIO_MANAGER_PHONE", DEFAULT_MANAGER_PHONE),
                System.getenv().getOrDefault("ASTUDIO_MANAGER_PASSWORD", DEFAULT_MANAGER_PASSWORD),
                UserRole.MANAGER,
                null,
                null
        );
        createBackupSnapshotSafe();
    }

    private Connection connect() throws SQLException {
        return java.sql.DriverManager.getConnection(url, user, password);
    }

    private void ensureUser(
            String fullName,
            String phone,
            String password,
            UserRole role,
            String securityQuestion,
            String securityAnswer
    ) {
        if (findUserByPhone(phone) != null) {
            return;
        }
        createUser(fullName, phone, password, role, securityQuestion, securityAnswer);
    }

    public User createUser(
            String fullName,
            String phone,
            String password,
            UserRole role,
            String securityQuestion,
            String securityAnswer
    ) {
        String sql = """
                INSERT INTO users(
                    full_name, phone, password_hash, role,
                    security_question, security_answer_hash, created_at, password_changed_at
                )
                VALUES(?,?,?,?,?,?,?,?)
                RETURNING id, created_at, password_changed_at
                """;
        LocalDateTime now = LocalDateTime.now();
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, fullName);
            ps.setString(2, phone);
            ps.setString(3, PasswordUtil.hash(password));
            ps.setString(4, role.name());
            if (securityQuestion == null || securityQuestion.isBlank()) {
                ps.setNull(5, Types.VARCHAR);
            } else {
                ps.setString(5, securityQuestion.trim());
            }
            if (securityAnswer == null || securityAnswer.isBlank()) {
                ps.setNull(6, Types.VARCHAR);
            } else {
                ps.setString(6, PasswordUtil.hash(normalizeAnswer(securityAnswer)));
            }
            ps.setTimestamp(7, Timestamp.valueOf(now));
            ps.setTimestamp(8, Timestamp.valueOf(now));

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    backupAfterMutation();
                    return new User(
                            rs.getInt("id"),
                            fullName,
                            phone,
                            PasswordUtil.hash(password),
                            role,
                            rs.getTimestamp("created_at").toLocalDateTime(),
                            rs.getTimestamp("password_changed_at").toLocalDateTime(),
                            false,
                            null
                    );
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Create user failed", e);
        }
        return null;
    }

    public User findUserByPhone(String phone) {
        String sql = """
                SELECT id, full_name, phone, password_hash, role, created_at, password_changed_at,
                       blocked_permanent, blocked_until
                FROM users
                WHERE phone = ?
                """;
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, phone);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    User user = mapUser(rs);
                    return normalizeBlockState(user);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Find user failed", e);
        }
        return null;
    }

    public User findUserById(int userId) {
        String sql = """
                SELECT id, full_name, phone, password_hash, role, created_at, password_changed_at,
                       blocked_permanent, blocked_until
                FROM users
                WHERE id = ?
                """;
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return normalizeBlockState(mapUser(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Find user by id failed", e);
        }
        return null;
    }

    public List<User> listUsers(String search) {
        String normalized = search == null ? "" : search.trim();
        String pattern = "%" + normalized + "%";
        String sql = """
                SELECT id, full_name, phone, password_hash, role, created_at, password_changed_at,
                       blocked_permanent, blocked_until
                FROM users
                WHERE (? = '' OR full_name ILIKE ? OR phone ILIKE ?)
                ORDER BY full_name
                """;
        List<User> users = new ArrayList<>();
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, normalized);
            ps.setString(2, pattern);
            ps.setString(3, pattern);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    users.add(normalizeBlockState(mapUser(rs)));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("List users failed", e);
        }
        return users;
    }

    public String getSecurityQuestionByUserId(int userId) {
        String sql = "SELECT security_question FROM users WHERE id = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("security_question");
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Get security question failed", e);
        }
        return null;
    }

    public boolean verifySecurityAnswer(int userId, String answer) {
        String sql = "SELECT security_answer_hash FROM users WHERE id = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
                String hash = rs.getString("security_answer_hash");
                if (hash == null || hash.isBlank()) {
                    return false;
                }
                return PasswordUtil.hash(normalizeAnswer(answer)).equals(hash);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Verify security answer failed", e);
        }
    }

    public String getRegistrationStatusMessage(String phone) {
        User existing = findUserByPhone(phone);
        if (existing == null) {
            return null;
        }
        String block = getBlockMessage(existing);
        if (block != null) {
            return block;
        }
        return "Пользователь с таким телефоном уже зарегистрирован.";
    }

    public String getBlockMessage(User user) {
        if (user == null) {
            return null;
        }
        if (user.isBlockedPermanent()) {
            return "Аккаунт заблокирован навсегда. Обратитесь к администратору.";
        }
        if (user.getBlockedUntil() != null && user.getBlockedUntil().isAfter(LocalDateTime.now())) {
            return "Аккаунт заблокирован до " + BLOCK_FORMAT.format(user.getBlockedUntil()) + ".";
        }
        return null;
    }
    public boolean blockUserForever(int userId) {
        String sql = "UPDATE users SET blocked_permanent = TRUE, blocked_until = NULL WHERE id = ? AND role = 'USER'";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            boolean changed = ps.executeUpdate() > 0;
            if (changed) {
                backupAfterMutation();
            }
            return changed;
        } catch (SQLException e) {
            throw new IllegalStateException("Block forever failed", e);
        }
    }

    public boolean blockUserUntil(int userId, LocalDateTime blockedUntil) {
        String sql = "UPDATE users SET blocked_permanent = FALSE, blocked_until = ? WHERE id = ? AND role = 'USER'";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setTimestamp(1, Timestamp.valueOf(blockedUntil));
            ps.setInt(2, userId);
            boolean changed = ps.executeUpdate() > 0;
            if (changed) {
                backupAfterMutation();
            }
            return changed;
        } catch (SQLException e) {
            throw new IllegalStateException("Block until failed", e);
        }
    }

    public boolean unblockUser(int userId) {
        String sql = "UPDATE users SET blocked_permanent = FALSE, blocked_until = NULL WHERE id = ? AND role = 'USER'";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            boolean changed = ps.executeUpdate() > 0;
            if (changed) {
                backupAfterMutation();
            }
            return changed;
        } catch (SQLException e) {
            throw new IllegalStateException("Unblock user failed", e);
        }
    }

    public boolean deleteUser(int userId) {
        String sql = "DELETE FROM users WHERE id = ? AND role = 'USER'";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            boolean changed = ps.executeUpdate() > 0;
            if (changed) {
                backupAfterMutation();
            }
            return changed;
        } catch (SQLException e) {
            throw new IllegalStateException("Delete user failed", e);
        }
    }

    public long getPasswordResetCooldownMinutes(int userId) {
        String sql = "SELECT last_password_reset_sent_at FROM users WHERE id = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return -1;
                }
                Timestamp ts = rs.getTimestamp("last_password_reset_sent_at");
                if (ts == null) {
                    return 0;
                }
                LocalDateTime last = ts.toLocalDateTime();
                long elapsed = Duration.between(last, LocalDateTime.now()).toMinutes();
                long remaining = 24 * 60 - elapsed;
                return Math.max(remaining, 0);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Get cooldown failed", e);
        }
    }

    public boolean updatePasswordByPhone(String phone, String newPassword) {
        String sql = "UPDATE users SET password_hash = ?, password_changed_at = now() WHERE phone = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, PasswordUtil.hash(newPassword));
            ps.setString(2, phone);
            boolean changed = ps.executeUpdate() > 0;
            if (changed) {
                backupAfterMutation();
            }
            return changed;
        } catch (SQLException e) {
            throw new IllegalStateException("Update password by phone failed", e);
        }
    }

    public boolean updatePasswordByUserId(int userId, String newPassword) {
        String sql = """
                UPDATE users
                SET password_hash = ?, password_changed_at = now(), last_password_reset_sent_at = now()
                WHERE id = ?
                """;
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, PasswordUtil.hash(newPassword));
            ps.setInt(2, userId);
            boolean changed = ps.executeUpdate() > 0;
            if (changed) {
                backupAfterMutation();
            }
            return changed;
        } catch (SQLException e) {
            throw new IllegalStateException("Update password by user id failed", e);
        }
    }

    public boolean storePasswordResetToken(int userId, String token, int minutesValid) {
        String invalidate = "UPDATE password_resets SET used = TRUE WHERE user_id = ? AND used = FALSE";
        String insert = """
                INSERT INTO password_resets(user_id, token_hash, expires_at, used, created_at)
                VALUES(?,?,?,?,now())
                """;
        String touch = "UPDATE users SET last_password_reset_sent_at = now() WHERE id = ?";
        try (Connection conn = connect()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(invalidate)) {
                ps.setInt(1, userId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(insert)) {
                ps.setInt(1, userId);
                ps.setString(2, PasswordUtil.hash(token));
                ps.setTimestamp(3, Timestamp.valueOf(LocalDateTime.now().plusMinutes(minutesValid)));
                ps.setBoolean(4, false);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(touch)) {
                ps.setInt(1, userId);
                ps.executeUpdate();
            }
            conn.commit();
            backupAfterMutation();
            return true;
        } catch (SQLException e) {
            throw new IllegalStateException("Store reset token failed", e);
        }
    }

    public boolean resetPasswordWithToken(int userId, String token, String newPassword) {
        String select = """
                SELECT id, token_hash, expires_at, used
                FROM password_resets
                WHERE user_id = ?
                ORDER BY created_at DESC
                LIMIT 1
                """;
        String markUsed = "UPDATE password_resets SET used = TRUE WHERE id = ?";
        String updatePwd = "UPDATE users SET password_hash = ?, password_changed_at = now() WHERE id = ?";
        try (Connection conn = connect()) {
            conn.setAutoCommit(false);
            Integer resetId = null;
            String tokenHash = null;
            Timestamp expiresAt = null;
            boolean used = true;
            try (PreparedStatement ps = conn.prepareStatement(select)) {
                ps.setInt(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        resetId = rs.getInt("id");
                        tokenHash = rs.getString("token_hash");
                        expiresAt = rs.getTimestamp("expires_at");
                        used = rs.getBoolean("used");
                    }
                }
            }
            if (resetId == null || used || expiresAt == null || expiresAt.toLocalDateTime().isBefore(LocalDateTime.now())) {
                conn.rollback();
                return false;
            }
            if (tokenHash == null || !PasswordUtil.hash(token).equals(tokenHash)) {
                conn.rollback();
                return false;
            }
            try (PreparedStatement ps = conn.prepareStatement(updatePwd)) {
                ps.setString(1, PasswordUtil.hash(newPassword));
                ps.setInt(2, userId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(markUsed)) {
                ps.setInt(1, resetId);
                ps.executeUpdate();
            }
            conn.commit();
            backupAfterMutation();
            return true;
        } catch (SQLException e) {
            throw new IllegalStateException("Reset password with token failed", e);
        }
    }

    public boolean updatePasswordByUserIdWithCurrent(int userId, String currentPassword, String newPassword) {
        User user = findUserById(userId);
        if (user == null) {
            return false;
        }
        if (!PasswordUtil.verify(currentPassword, user.getPasswordHash())) {
            return false;
        }
        String sql = "UPDATE users SET password_hash = ?, password_changed_at = now() WHERE id = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, PasswordUtil.hash(newPassword));
            ps.setInt(2, userId);
            boolean changed = ps.executeUpdate() > 0;
            if (changed) {
                backupAfterMutation();
            }
            return changed;
        } catch (SQLException e) {
            throw new IllegalStateException("Update own password failed", e);
        }
    }

    public void createAppointment(int userId, String service, Date date, String time, AppointmentStatus status) {
        String conflict = findBookingConflict(date, time, 90);
        if (conflict != null) {
            throw new IllegalStateException(conflict);
        }
        String sql = "INSERT INTO appointments(user_id, service, date, time, status, created_at) VALUES(?,?,?,?,?,now())";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, service);
            ps.setDate(3, date);
            ps.setString(4, normalizeTime(time));
            ps.setString(5, status.name());
            ps.executeUpdate();
            backupAfterMutation();
        } catch (SQLException e) {
            throw new IllegalStateException("Create appointment failed", e);
        }
    }

    public String findBookingConflict(Date date, String time, int minGapMinutes) {
        LocalTime requested;
        try {
            requested = LocalTime.parse(normalizeTime(time), TIME_FORMAT);
        } catch (DateTimeParseException ex) {
            return "Неверный формат времени. Используйте HH:mm.";
        }

        String sql = "\n                SELECT time\n                FROM appointments\n                WHERE date = ?\n                  AND status <> 'CANCELED'\n                ";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, date);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String existingRaw = rs.getString("time");
                    LocalTime existing;
                    try {
                        existing = LocalTime.parse(normalizeTime(existingRaw), TIME_FORMAT);
                    } catch (DateTimeParseException ignored) {
                        continue;
                    }
                    long diff = Math.abs(Duration.between(requested, existing).toMinutes());
                    if (diff == 0) {
                        return "На это время уже есть запись.";
                    }
                    if (diff < minGapMinutes) {
                        return "Между записями должно быть минимум 1.5 часа.";
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Check booking conflict failed", e);
        }
        return null;
    }
    
    public void updateAppointmentStatus(int id, AppointmentStatus status) {
        String sql = "UPDATE appointments SET status = ? WHERE id = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setInt(2, id);
            if (ps.executeUpdate() > 0) {
                backupAfterMutation();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Update appointment failed", e);
        }
    }

    public boolean markAttendedWithIncome(int appointmentId, String service, BigDecimal amount) {
        String lockSql = "SELECT income_added FROM appointments WHERE id = ? FOR UPDATE";
        String markSql = "UPDATE appointments SET status = ?, income_added = TRUE WHERE id = ?";
        String txSql = "INSERT INTO transactions(type, amount, note) VALUES('INCOME', ?, ?)";
        try (Connection conn = connect()) {
            conn.setAutoCommit(false);
            try (PreparedStatement lock = conn.prepareStatement(lockSql)) {
                lock.setInt(1, appointmentId);
                try (ResultSet rs = lock.executeQuery()) {
                    if (!rs.next()) {
                        conn.rollback();
                        return false;
                    }
                    if (rs.getBoolean("income_added")) {
                        try (PreparedStatement markOnlyStatus = conn.prepareStatement("UPDATE appointments SET status = ? WHERE id = ?")) {
                            markOnlyStatus.setString(1, AppointmentStatus.ATTENDED.name());
                            markOnlyStatus.setInt(2, appointmentId);
                            markOnlyStatus.executeUpdate();
                        }
                        conn.commit();
                        backupAfterMutation();
                        return false;
                    }
                }
            }

            try (PreparedStatement mark = conn.prepareStatement(markSql)) {
                mark.setString(1, AppointmentStatus.ATTENDED.name());
                mark.setInt(2, appointmentId);
                mark.executeUpdate();
            }
            try (PreparedStatement tx = conn.prepareStatement(txSql)) {
                tx.setBigDecimal(1, amount);
                tx.setString(2, "Доход за услугу: " + service + " (запись #" + appointmentId + ")");
                tx.executeUpdate();
            }
            conn.commit();
            backupAfterMutation();
            return true;
        } catch (SQLException e) {
            throw new IllegalStateException("Mark attended with income failed", e);
        }
    }

    public List<Appointment> listAppointmentsWithClient() {
        String sql = """
                SELECT a.id, a.service, a.date, a.time, a.status, a.created_at, u.full_name, u.phone
                FROM appointments a
                JOIN users u ON u.id = a.user_id
                ORDER BY a.date, a.time
                """;
        List<Appointment> list = new ArrayList<>();
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Appointment(
                        rs.getInt("id"),
                        rs.getString("service"),
                        rs.getDate("date"),
                        rs.getString("time"),
                        rs.getString("status"),
                        rs.getString("full_name"),
                        rs.getString("phone"),
                        rs.getTimestamp("created_at")
                ));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("List appointments failed", e);
        }
        return list;
    }

    public List<Appointment> listAppointmentsByUser(int userId) {
        String sql = """
                SELECT id, service, date, time, status, created_at
                FROM appointments
                WHERE user_id = ?
                ORDER BY date, time
                """;
        List<Appointment> list = new ArrayList<>();
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Appointment(
                            rs.getInt("id"),
                            rs.getString("service"),
                            rs.getDate("date"),
                            rs.getString("time"),
                            rs.getString("status"),
                            null,
                            null,
                            rs.getTimestamp("created_at")
                    ));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("List user appointments failed", e);
        }
        return list;
    }

    public void upsertProduct(String name, int deltaQty) {
        String select = "SELECT id, quantity FROM products WHERE name = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(select)) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int id = rs.getInt("id");
                    int current = rs.getInt("quantity");
                    int updated = current + deltaQty;
                    try (PreparedStatement upd = conn.prepareStatement("UPDATE products SET quantity = ? WHERE id = ?")) {
                        upd.setInt(1, updated);
                        upd.setInt(2, id);
                        upd.executeUpdate();
                    }
                } else {
                    try (PreparedStatement ins = conn.prepareStatement("INSERT INTO products(name, quantity) VALUES(?,?)")) {
                        ins.setString(1, name);
                        ins.setInt(2, deltaQty);
                        ins.executeUpdate();
                    }
                }
                backupAfterMutation();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Upsert product failed", e);
        }
    }

    public List<Product> listProducts() {
        List<Product> list = new ArrayList<>();
        try (Connection conn = connect();
             PreparedStatement ps = conn.prepareStatement("SELECT id, name, quantity FROM products ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Product(
                        rs.getInt("id"),
                        rs.getString("name"),
                        rs.getInt("quantity")
                ));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("List products failed", e);
        }
        return list;
    }

    public void ensureServiceCatalog(Map<String, BigDecimal> defaults) {
        if (defaults == null || defaults.isEmpty()) {
            return;
        }
        String sql = """
                INSERT INTO service_prices(service_name, price)
                VALUES(?, ?)
                ON CONFLICT(service_name) DO NOTHING
                """;
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Map.Entry<String, BigDecimal> entry : defaults.entrySet()) {
                String serviceName = entry.getKey();
                BigDecimal price = entry.getValue();
                if (serviceName == null || serviceName.isBlank() || price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                ps.setString(1, serviceName.trim());
                ps.setBigDecimal(2, price);
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (SQLException e) {
            throw new IllegalStateException("Ensure service catalog failed", e);
        }
    }

    public List<ServicePrice> listServicePrices() {
        List<ServicePrice> list = new ArrayList<>();
        String sql = "SELECT id, service_name, price FROM service_prices ORDER BY service_name";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new ServicePrice(
                        rs.getInt("id"),
                        rs.getString("service_name"),
                        rs.getBigDecimal("price")
                ));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("List service prices failed", e);
        }
        return list;
    }

    public BigDecimal findServicePrice(String serviceName) {
        if (serviceName == null || serviceName.isBlank()) {
            return null;
        }
        String sql = "SELECT price FROM service_prices WHERE service_name = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, serviceName.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getBigDecimal("price");
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Find service price failed", e);
        }
        return null;
    }

    public boolean createServicePrice(String serviceName, BigDecimal price) {
        String sql = "INSERT INTO service_prices(service_name, price) VALUES(?, ?)";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, serviceName.trim());
            ps.setBigDecimal(2, price);
            boolean changed = ps.executeUpdate() > 0;
            if (changed) {
                backupAfterMutation();
            }
            return changed;
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                return false;
            }
            throw new IllegalStateException("Create service price failed", e);
        }
    }

    public boolean updateServicePrice(int id, String serviceName, BigDecimal price) {
        String sql = "UPDATE service_prices SET service_name = ?, price = ? WHERE id = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, serviceName.trim());
            ps.setBigDecimal(2, price);
            ps.setInt(3, id);
            boolean changed = ps.executeUpdate() > 0;
            if (changed) {
                backupAfterMutation();
            }
            return changed;
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                return false;
            }
            throw new IllegalStateException("Update service price failed", e);
        }
    }

    public void addTransaction(String type, BigDecimal amount, String note) {
        String sql = "INSERT INTO transactions(type, amount, note) VALUES(?,?,?)";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, type);
            ps.setBigDecimal(2, amount);
            if (note == null || note.isBlank()) {
                ps.setNull(3, Types.VARCHAR);
            } else {
                ps.setString(3, note);
            }
            ps.executeUpdate();
            backupAfterMutation();
        } catch (SQLException e) {
            throw new IllegalStateException("Add transaction failed", e);
        }
    }

    public List<Transaction> listTransactions() {
        List<Transaction> list = new ArrayList<>();
        String sql = "SELECT id, type, amount, note, created_at FROM transactions ORDER BY created_at DESC";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Transaction(
                        rs.getInt("id"),
                        rs.getString("type"),
                        rs.getBigDecimal("amount"),
                        rs.getString("note"),
                        rs.getTimestamp("created_at")
                ));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("List transactions failed", e);
        }
        return list;
    }

    public BigDecimal sumTransactions(String type) {
        String sql = "SELECT COALESCE(SUM(amount), 0) AS total FROM transactions WHERE type = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, type);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getBigDecimal("total");
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Sum transactions failed", e);
        }
        return BigDecimal.ZERO;
    }

    public synchronized void createBackupSnapshotSafe() {
        try {
            createBackupSnapshot();
        } catch (Exception ex) {
            System.err.println("Backup creation skipped: " + ex.getMessage());
        }
    }

    public synchronized void createBackupSnapshot() {
        try {
            ensureBackupDir();
            try (Connection conn = connect()) {
                String script = buildBackupScript(conn);
                if (script.isBlank()) {
                    return;
                }
                Path target = backupDir.resolve("astudio-backup-" + BACKUP_FILE_FORMAT.format(LocalDateTime.now()) + ".sql");
                Files.writeString(
                        target,
                        script,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE
                );
            }
            trimBackupDirectory();
        } catch (IOException e) {
            throw new UncheckedIOException("Backup write failed", e);
        } catch (SQLException e) {
            throw new IllegalStateException("Backup query failed", e);
        }
    }

    private void restoreFromLatestBackupIfDatabaseEmpty(Connection conn) throws SQLException {
        if (hasAnyData(conn)) {
            return;
        }
        Path latest = latestBackupFile();
        if (latest == null) {
            return;
        }
        try {
            restoreBackup(conn, latest);
        } catch (SQLException | IOException e) {
            System.err.println("Auto-recovery skipped: " + e.getMessage());
        }
    }

    private boolean hasAnyData(Connection conn) throws SQLException {
        for (String table : BACKUP_TABLE_ORDER) {
            if (countRows(conn, table) > 0) {
                return true;
            }
        }
        return false;
    }

    private long countRows(Connection conn, String table) throws SQLException {
        String sql = "SELECT COUNT(*) AS cnt FROM " + table;
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getLong("cnt");
            }
            return 0L;
        }
    }

    private void restoreBackup(Connection conn, Path backupFile) throws SQLException, IOException {
        String script = Files.readString(backupFile, StandardCharsets.UTF_8);
        List<String> statements = splitSqlStatements(script);
        if (statements.isEmpty()) {
            return;
        }

        boolean previousAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try (Statement st = conn.createStatement()) {
            st.execute("TRUNCATE TABLE password_resets, transactions, service_prices, products, appointments, users RESTART IDENTITY CASCADE");
            for (String statement : statements) {
                if (statement.isBlank()) {
                    continue;
                }
                st.execute(statement);
            }
            refreshSequences(conn);
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(previousAutoCommit);
        }
    }

    private void refreshSequences(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            for (String table : BACKUP_TABLE_ORDER) {
                String sql = """
                        SELECT setval(
                            pg_get_serial_sequence('%s', 'id'),
                            COALESCE((SELECT MAX(id) FROM %s), 1),
                            (SELECT COUNT(*) > 0 FROM %s)
                        )
                        """.formatted(table, table, table);
                st.execute(sql);
            }
        }
    }

    private String buildBackupScript(Connection conn) throws SQLException {
        StringBuilder sb = new StringBuilder();
        for (String table : BACKUP_TABLE_ORDER) {
            appendTableDump(conn, table, sb);
        }
        return sb.toString();
    }

    private void appendTableDump(Connection conn, String table, StringBuilder sb) throws SQLException {
        String query = "SELECT * FROM " + table + " ORDER BY id";
        try (PreparedStatement ps = conn.prepareStatement(query); ResultSet rs = ps.executeQuery()) {
            int columnCount = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                sb.append("INSERT INTO ").append(table).append(" (");
                for (int i = 1; i <= columnCount; i++) {
                    if (i > 1) {
                        sb.append(", ");
                    }
                    sb.append(rs.getMetaData().getColumnName(i));
                }
                sb.append(") VALUES (");
                for (int i = 1; i <= columnCount; i++) {
                    if (i > 1) {
                        sb.append(", ");
                    }
                    sb.append(sqlLiteral(rs.getObject(i)));
                }
                sb.append(");\n");
            }
        }
    }

    private String sqlLiteral(Object value) {
        if (value == null) {
            return "NULL";
        }
        if (value instanceof BigDecimal number) {
            return number.toPlainString();
        }
        if (value instanceof Number) {
            return value.toString();
        }
        if (value instanceof Boolean bool) {
            return bool ? "TRUE" : "FALSE";
        }
        return "'" + escapeSql(String.valueOf(value)) + "'";
    }

    private String escapeSql(String value) {
        return value.replace("'", "''");
    }

    private List<String> splitSqlStatements(String script) {
        List<String> statements = new ArrayList<>();
        if (script == null || script.isBlank()) {
            return statements;
        }

        StringBuilder current = new StringBuilder();
        boolean inString = false;
        for (int i = 0; i < script.length(); i++) {
            char ch = script.charAt(i);
            if (ch == '\'') {
                current.append(ch);
                if (inString) {
                    if (i + 1 < script.length() && script.charAt(i + 1) == '\'') {
                        current.append(script.charAt(i + 1));
                        i++;
                    } else {
                        inString = false;
                    }
                } else {
                    inString = true;
                }
                continue;
            }
            if (ch == ';' && !inString) {
                String stmt = current.toString().trim();
                if (!stmt.isBlank()) {
                    statements.add(stmt);
                }
                current.setLength(0);
                continue;
            }
            current.append(ch);
        }

        String tail = current.toString().trim();
        if (!tail.isBlank()) {
            statements.add(tail);
        }
        return statements;
    }

    private Path latestBackupFile() {
        if (!Files.isDirectory(backupDir)) {
            return null;
        }
        try (Stream<Path> files = Files.list(backupDir)) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().startsWith("astudio-backup-"))
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .max(Comparator.comparing(path -> path.getFileName().toString()))
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private void ensureBackupDir() throws IOException {
        if (!Files.isDirectory(backupDir)) {
            Files.createDirectories(backupDir);
        }
    }

    private void trimBackupDirectory() throws IOException {
        if (!Files.isDirectory(backupDir)) {
            return;
        }
        try (Stream<Path> files = Files.list(backupDir)) {
            List<Path> backups = files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().startsWith("astudio-backup-"))
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparing((Path path) -> path.getFileName().toString()).reversed())
                    .toList();
            for (int i = BACKUP_KEEP_FILES; i < backups.size(); i++) {
                Files.deleteIfExists(backups.get(i));
            }
        }
    }

    private void backupAfterMutation() {
        createBackupSnapshotSafe();
    }

    private User mapUser(ResultSet rs) throws SQLException {
        Timestamp blockedUntil = rs.getTimestamp("blocked_until");
        return new User(
                rs.getInt("id"),
                rs.getString("full_name"),
                rs.getString("phone"),
                rs.getString("password_hash"),
                UserRole.valueOf(rs.getString("role")),
                rs.getTimestamp("created_at").toLocalDateTime(),
                rs.getTimestamp("password_changed_at").toLocalDateTime(),
                rs.getBoolean("blocked_permanent"),
                blockedUntil == null ? null : blockedUntil.toLocalDateTime()
        );
    }

    private User normalizeBlockState(User user) {
        if (user == null) {
            return null;
        }
        if (user.isBlockedPermanent()) {
            return user;
        }
        LocalDateTime blockedUntil = user.getBlockedUntil();
        if (blockedUntil == null || blockedUntil.isAfter(LocalDateTime.now())) {
            return user;
        }
        unblockUser(user.getId());
        return new User(
                user.getId(),
                user.getFullName(),
                user.getPhone(),
                user.getPasswordHash(),
                user.getRole(),
                user.getCreatedAt(),
                user.getPasswordChangedAt(),
                false,
                null
        );
    }

    private String normalizeTime(String time) {
        if (time == null) {
            return "";
        }
        String cleaned = time.trim().replace('.', ':');
        LocalTime parsed = LocalTime.parse(cleaned, TIME_FORMAT);
        return parsed.format(TIME_FORMAT);
    }

    private String normalizeAnswer(String answer) {
        if (answer == null) {
            return "";
        }
        return answer.trim().toLowerCase();
    }
}



