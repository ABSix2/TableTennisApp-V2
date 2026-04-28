package com.tt.database;

import com.tt.models.Player;
import com.tt.models.Slot;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.util.logging.Logger;

public class DatabaseManager {

    private static final Logger LOGGER = Logger.getLogger(DatabaseManager.class.getName());

    private static final String STATUS_BOOKED = "booked";
    private static final String STATUS_COMPLETED = "completed";
    private static final String STATUS_NO_SHOW = "no_show";
    private static final String STATUS_CANCELLED_INCOMPLETE = "cancelled_incomplete";

    private static final int DEFAULT_WEEKLY_CREDITS = 3;
    private static final int DEFAULT_ELO = 1000;
    private static final int ELO_MIN = 100;
    private static final int RESULT_ENTRY_GRACE_MINUTES = 30;

    private static final DateTimeFormatter SLOT_TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter DB_DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static Connection getConnection() throws SQLException {
        String dbUrl = System.getProperty("tt.db.url");
        if (dbUrl == null || dbUrl.trim().isEmpty()) {
            dbUrl = "jdbc:sqlite:" + resolveDefaultDatabasePath();
        }
        return DriverManager.getConnection(dbUrl);
    }

    private static String resolveDefaultDatabasePath() throws SQLException {
        try {
            String localAppData = System.getenv("LOCALAPPDATA");
            Path dbDirectory;

            if (localAppData != null && !localAppData.trim().isEmpty()) {
                dbDirectory = Paths.get(localAppData, "TableTennisApp");
            } else {
                dbDirectory = Paths.get(System.getProperty("user.home"), ".tabletennisapp");
            }

            Files.createDirectories(dbDirectory);
            Path preferredDb = dbDirectory.resolve("tabletennis.db").toAbsolutePath().normalize();
            if (Files.exists(preferredDb)) {
                return preferredDb.toString();
            }

            Path workspaceDb = Paths.get("tabletennis.db").toAbsolutePath().normalize();
            if (Files.exists(workspaceDb) && !workspaceDb.equals(preferredDb)) {
                // One-time migration to keep existing data when moving from workspace DB to app-data DB.
                Files.copy(workspaceDb, preferredDb, StandardCopyOption.REPLACE_EXISTING);
            }

            return preferredDb.toString();
        } catch (IOException e) {
            throw new SQLException("Unable to create the application database directory.", e);
        }
    }

    public static void initializeDatabase() {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {

            stmt.execute("PRAGMA foreign_keys = ON");
            createTables(stmt);
            applyMigrations(conn, stmt);
            createIndexes(stmt);
            seedPingPongTables(conn);
            ensureDefaultAdmin(conn);
            backfillSlotDatesIfMissing(conn);
            backfillBookingDateTimes(conn);
            resetWeeklyCreditsIfNeeded(conn);

            LOGGER.info("Database initialized successfully.");
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Database initialization failed", e);
        }
    }

    private static void createTables(Statement stmt) throws SQLException {
        stmt.execute("""
            CREATE TABLE IF NOT EXISTS players (
                cms_id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                email TEXT NOT NULL UNIQUE,
                password TEXT NOT NULL,
                weekly_credits INTEGER DEFAULT 3,
                penalty_count INTEGER DEFAULT 0,
                user_role TEXT DEFAULT 'PLAYER',
                referred_by_cms_id TEXT,
                elo_rating INTEGER DEFAULT 1000,
                last_credit_reset_week TEXT,
                FOREIGN KEY (referred_by_cms_id) REFERENCES players(cms_id)
            )
            """);

        stmt.execute("""
            CREATE TABLE IF NOT EXISTS ping_pong_tables (
                table_id INTEGER PRIMARY KEY,
                location TEXT,
                condition TEXT
            )
            """);

        stmt.execute("""
            CREATE TABLE IF NOT EXISTS slots (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                table_id INTEGER NOT NULL,
                day TEXT NOT NULL,
                slot_date TEXT,
                time TEXT NOT NULL,
                is_available INTEGER DEFAULT 1,
                FOREIGN KEY (table_id) REFERENCES ping_pong_tables(table_id)
            )
            """);

        stmt.execute("""
            CREATE TABLE IF NOT EXISTS bookings (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                cms_id TEXT NOT NULL,
                slot_id INTEGER NOT NULL,
                match_type TEXT NOT NULL,
                status TEXT DEFAULT 'booked',
                booked_for_start_at TEXT,
                booked_for_end_at TEXT,
                penalty_applied INTEGER DEFAULT 0,
                FOREIGN KEY (cms_id) REFERENCES players(cms_id),
                FOREIGN KEY (slot_id) REFERENCES slots(id)
            )
            """);

        stmt.execute("""
            CREATE TABLE IF NOT EXISTS matches (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                slot_id INTEGER NOT NULL,
                match_type TEXT NOT NULL,
                winner_cms TEXT NOT NULL,
                played_at TEXT NOT NULL,
                FOREIGN KEY (slot_id) REFERENCES slots(id),
                FOREIGN KEY (winner_cms) REFERENCES players(cms_id)
            )
            """);

        stmt.execute("""
            CREATE TABLE IF NOT EXISTS match_players (
                match_id INTEGER NOT NULL,
                cms_id TEXT NOT NULL,
                score INTEGER DEFAULT 0,
                result TEXT NOT NULL,
                FOREIGN KEY (match_id) REFERENCES matches(id),
                FOREIGN KEY (cms_id) REFERENCES players(cms_id)
            )
            """);

        stmt.execute("""
            CREATE TABLE IF NOT EXISTS penalty_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                cms_id TEXT NOT NULL,
                booking_id INTEGER,
                slot_id INTEGER,
                date TEXT NOT NULL,
                reason TEXT NOT NULL,
                FOREIGN KEY (cms_id) REFERENCES players(cms_id),
                FOREIGN KEY (booking_id) REFERENCES bookings(id),
                FOREIGN KEY (slot_id) REFERENCES slots(id)
            )
            """);

        stmt.execute("""
            CREATE TABLE IF NOT EXISTS live_availability (
                cms_id TEXT PRIMARY KEY,
                is_available INTEGER DEFAULT 0,
                updated_at TEXT NOT NULL,
                expires_at TEXT NOT NULL,
                FOREIGN KEY (cms_id) REFERENCES players(cms_id)
            )
            """);
    }

    private static void applyMigrations(Connection conn, Statement stmt) throws SQLException {
        if (!columnExists(conn, "players", "user_role")) {
            stmt.execute("ALTER TABLE players ADD COLUMN user_role TEXT DEFAULT 'PLAYER'");
        }
        if (!columnExists(conn, "players", "referred_by_cms_id")) {
            stmt.execute("ALTER TABLE players ADD COLUMN referred_by_cms_id TEXT");
        }
        if (!columnExists(conn, "players", "elo_rating")) {
            stmt.execute("ALTER TABLE players ADD COLUMN elo_rating INTEGER DEFAULT 1000");
        }
        if (!columnExists(conn, "players", "last_credit_reset_week")) {
            stmt.execute("ALTER TABLE players ADD COLUMN last_credit_reset_week TEXT");
        }

        if (!columnExists(conn, "slots", "slot_date")) {
            stmt.execute("ALTER TABLE slots ADD COLUMN slot_date TEXT");
        }

        if (!columnExists(conn, "bookings", "booked_for_start_at")) {
            stmt.execute("ALTER TABLE bookings ADD COLUMN booked_for_start_at TEXT");
        }
        if (!columnExists(conn, "bookings", "booked_for_end_at")) {
            stmt.execute("ALTER TABLE bookings ADD COLUMN booked_for_end_at TEXT");
        }
        if (!columnExists(conn, "bookings", "penalty_applied")) {
            stmt.execute("ALTER TABLE bookings ADD COLUMN penalty_applied INTEGER DEFAULT 0");
        }

        if (!columnExists(conn, "match_players", "result")) {
            stmt.execute("ALTER TABLE match_players ADD COLUMN result TEXT");
        }

        if (!columnExists(conn, "penalty_logs", "booking_id")) {
            stmt.execute("ALTER TABLE penalty_logs ADD COLUMN booking_id INTEGER");
        }
        if (!columnExists(conn, "penalty_logs", "slot_id")) {
            stmt.execute("ALTER TABLE penalty_logs ADD COLUMN slot_id INTEGER");
        }

        if (!columnExists(conn, "live_availability", "updated_at")) {
            stmt.execute("ALTER TABLE live_availability ADD COLUMN updated_at TEXT");
            stmt.execute("UPDATE live_availability SET updated_at = datetime('now', 'localtime') WHERE updated_at IS NULL");
        }
        if (!columnExists(conn, "live_availability", "expires_at")) {
            stmt.execute("ALTER TABLE live_availability ADD COLUMN expires_at TEXT");
            stmt.execute("UPDATE live_availability SET expires_at = datetime('now', 'localtime', '+10 minutes') WHERE expires_at IS NULL");
        }

        if (columnExists(conn, "players", "is_admin")) {
            stmt.execute("""
                UPDATE players
                SET user_role = CASE WHEN is_admin = 1 THEN 'ADMIN' ELSE 'PLAYER' END
                WHERE user_role IS NULL OR TRIM(user_role) = ''
                """);
        }
        stmt.execute("UPDATE players SET user_role = 'PLAYER' WHERE user_role IS NULL OR TRIM(user_role) = ''");
        stmt.execute("UPDATE players SET weekly_credits = 3 WHERE weekly_credits IS NULL");
        stmt.execute("UPDATE players SET penalty_count = 0 WHERE penalty_count IS NULL");
        stmt.execute("UPDATE players SET elo_rating = 1000 WHERE elo_rating IS NULL");

        migrateLegacySlotsTableIfNeeded(conn);
        backfillMatchPlayerResults(conn);
    }

    private static void backfillMatchPlayerResults(Connection conn) throws SQLException {
        if (!columnExists(conn, "match_players", "result")) {
            return;
        }

        String resultExpr = columnExists(conn, "matches", "winner_cms_2")
                ? "CASE WHEN match_players.cms_id = m.winner_cms OR match_players.cms_id = m.winner_cms_2 THEN 'WINNER' ELSE 'LOSER' END"
                : "CASE WHEN match_players.cms_id = m.winner_cms THEN 'WINNER' ELSE 'LOSER' END";

        String sql = """
            UPDATE match_players
            SET result = (
                SELECT %s
                FROM matches m
                WHERE m.id = match_players.match_id
            )
            WHERE result IS NULL OR TRIM(result) = ''
            """.formatted(resultExpr);

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.executeUpdate();
        }
    }

    private static void createIndexes(Statement stmt) throws SQLException {
        // Drop existing indexes if they exist to avoid conflicts
        try {
            stmt.execute("DROP INDEX IF EXISTS idx_slots_unique");
        } catch (SQLException e) {
            // Index might not exist, continue
        }

        // Remove duplicate slots before creating unique index
        try {
            stmt.execute("""
                DELETE FROM slots WHERE rowid NOT IN (
                    SELECT MIN(rowid) FROM slots 
                    GROUP BY table_id, slot_date, time
                )
                """);
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to remove duplicate slots", e);
        }

        // Now create indexes safely
        try {
            stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS idx_slots_unique ON slots(table_id, slot_date, time)");
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to create unique index on slots, continuing anyway", e);
        }

        try {
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_bookings_slot_status ON bookings(slot_id, status)");
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to create index on bookings", e);
        }

        try {
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_bookings_cms_status ON bookings(cms_id, status)");
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to create index on bookings cms_status", e);
        }

        try {
            stmt.execute("DROP INDEX IF EXISTS idx_match_players_unique");
            stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS idx_match_players_unique ON match_players(match_id, cms_id)");
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to create unique index on match_players", e);
        }

        try {
            stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS idx_penalty_logs_booking ON penalty_logs(booking_id) WHERE booking_id IS NOT NULL");
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to create unique index on penalty_logs", e);
        }

        try {
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_live_availability_active ON live_availability(is_available, expires_at)");
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to create index on live_availability", e);
        }
    }

    private static boolean columnExists(Connection conn, String tableName, String columnName) {
        String sql = "PRAGMA table_info(" + tableName + ")";
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                if (columnName.equalsIgnoreCase(rs.getString("name"))) {
                    return true;
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Column metadata lookup failed for {0}.{1}", new Object[]{tableName, columnName});
        }
        return false;
    }

    private static void migrateLegacySlotsTableIfNeeded(Connection conn) throws SQLException {
        boolean hasTableId = columnExists(conn, "slots", "table_id");
        boolean hasTableNumber = columnExists(conn, "slots", "table_number");
        boolean hasDay = columnExists(conn, "slots", "day");
        boolean hasSlotDay = columnExists(conn, "slots", "slot_day");
        boolean hasSlotDate = columnExists(conn, "slots", "slot_date");

        if (hasTableId && !hasTableNumber && hasDay && !hasSlotDay && hasSlotDate) {
            return;
        }

        boolean previousAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);

        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = OFF");
            stmt.execute("DROP TABLE IF EXISTS slots_new");
            stmt.execute("""
                CREATE TABLE slots_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    table_id INTEGER NOT NULL,
                    day TEXT NOT NULL,
                    slot_date TEXT,
                    time TEXT NOT NULL,
                    is_available INTEGER DEFAULT 1,
                    FOREIGN KEY (table_id) REFERENCES ping_pong_tables(table_id)
                )
                """);

            String tableExpr;
            if (hasTableId && hasTableNumber) {
                tableExpr = "COALESCE(table_id, table_number, 1)";
            } else if (hasTableId) {
                tableExpr = "COALESCE(table_id, 1)";
            } else if (hasTableNumber) {
                tableExpr = "COALESCE(table_number, 1)";
            } else {
                tableExpr = "1";
            }

            String dayExpr;
            if (hasDay && hasSlotDay) {
                dayExpr = "COALESCE(day, slot_day, 'Monday')";
            } else if (hasDay) {
                dayExpr = "COALESCE(day, 'Monday')";
            } else if (hasSlotDay) {
                dayExpr = "COALESCE(slot_day, 'Monday')";
            } else {
                dayExpr = "'Monday'";
            }

            String slotDateExpr = hasSlotDate ? "slot_date" : "NULL";

            stmt.execute("""
                INSERT INTO slots_new (id, table_id, day, slot_date, time, is_available)
                SELECT id,
                       %s,
                       %s,
                       %s,
                       time,
                       COALESCE(is_available, 1)
                FROM slots
                """.formatted(tableExpr, dayExpr, slotDateExpr));

            stmt.execute("DROP TABLE slots");
            stmt.execute("ALTER TABLE slots_new RENAME TO slots");

            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("PRAGMA foreign_keys = ON");
            }
            conn.setAutoCommit(previousAutoCommit);
        }
    }

    private static void seedPingPongTables(Connection conn) throws SQLException {
        String sql = "INSERT OR IGNORE INTO ping_pong_tables (table_id, location, condition) VALUES (?, ?, ?)";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, 1);
            stmt.setString(2, "Main Hall");
            stmt.setString(3, "Good");
            stmt.addBatch();

            stmt.setInt(1, 2);
            stmt.setString(2, "Main Hall");
            stmt.setString(3, "Good");
            stmt.addBatch();

            stmt.executeBatch();
        }
    }

    private static void ensureDefaultAdmin(Connection conn) throws SQLException {
        String sql = """
            INSERT OR IGNORE INTO players (cms_id, name, email, password, weekly_credits, penalty_count, user_role, elo_rating)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, "admin");
            stmt.setString(2, "Administrator");
            stmt.setString(3, "admin@tableup.local");
            stmt.setString(4, "admin123");
            stmt.setInt(5, DEFAULT_WEEKLY_CREDITS);
            stmt.setInt(6, 0);
            stmt.setString(7, "ADMIN");
            stmt.setInt(8, DEFAULT_ELO);
            stmt.executeUpdate();
        }
    }

    private static void backfillSlotDatesIfMissing(Connection conn) throws SQLException {
        String selectSql = "SELECT id, day FROM slots WHERE slot_date IS NULL OR TRIM(slot_date) = ''";
        String updateSql = "UPDATE slots SET slot_date = ? WHERE id = ?";

        try (PreparedStatement selectStmt = conn.prepareStatement(selectSql);
             PreparedStatement updateStmt = conn.prepareStatement(updateSql);
             ResultSet rs = selectStmt.executeQuery()) {

            LocalDate today = LocalDate.now();
            while (rs.next()) {
                int id = rs.getInt("id");
                DayOfWeek target = parseDay(rs.getString("day"));
                LocalDate slotDate = today.with(TemporalAdjusters.nextOrSame(target));

                updateStmt.setString(1, slotDate.toString());
                updateStmt.setInt(2, id);
                updateStmt.addBatch();
            }
            updateStmt.executeBatch();
        }
    }

    private static void backfillBookingDateTimes(Connection conn) throws SQLException {
        String sql = """
            SELECT b.id, s.slot_date, s.time
            FROM bookings b
            JOIN slots s ON s.id = b.slot_id
            WHERE b.booked_for_start_at IS NULL
               OR b.booked_for_end_at IS NULL
               OR TRIM(b.booked_for_start_at) = ''
               OR TRIM(b.booked_for_end_at) = ''
            """;

        String updateSql = "UPDATE bookings SET booked_for_start_at = ?, booked_for_end_at = ? WHERE id = ?";

        try (PreparedStatement select = conn.prepareStatement(sql);
             PreparedStatement update = conn.prepareStatement(updateSql);
             ResultSet rs = select.executeQuery()) {

            while (rs.next()) {
                DateTimeRange range = resolveSlotDateTimeRangeFromDate(rs.getString("slot_date"), rs.getString("time"));
                update.setString(1, range.startAt);
                update.setString(2, range.endAt);
                update.setInt(3, rs.getInt("id"));
                update.addBatch();
            }
            update.executeBatch();
        }
    }

    public static void populateSlots() {
        ensureSlotsForWeek(LocalDate.now());
        ensureSlotsForWeek(LocalDate.now().plusWeeks(1));
    }

    public static void ensureSlotsForWeek(LocalDate anchorDate) {
        String[] times = {
            "9:00-10:00", "10:00-11:00", "11:00-12:00", "12:00-13:00",
            "13:00-14:00", "14:00-15:00", "15:00-16:00", "16:00-17:00"
        };

        LocalDate monday = anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        String sql = "INSERT OR IGNORE INTO slots (table_id, day, slot_date, time, is_available) VALUES (?, ?, ?, ?, 1)";

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            seedPingPongTables(conn);

            for (int tableId = 1; tableId <= 2; tableId++) {
                for (int dayOffset = 0; dayOffset < 5; dayOffset++) {
                    LocalDate date = monday.plusDays(dayOffset);
                    String day = date.getDayOfWeek().name().substring(0, 1)
                            + date.getDayOfWeek().name().substring(1).toLowerCase();

                    for (String time : times) {
                        stmt.setInt(1, tableId);
                        stmt.setString(2, day);
                        stmt.setString(3, date.toString());
                        stmt.setString(4, time);
                        stmt.addBatch();
                    }
                }
            }
            stmt.executeBatch();
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Unable to ensure weekly slots", e);
        }
    }

    public static List<Slot> getAvailableSlots(LocalDate selectedDate) {
        processLifecycleMaintenance();
        ensureSlotsForWeek(selectedDate);

        List<Slot> slots = new ArrayList<>();
        String sql = """
            SELECT id, table_id, day, slot_date, time, is_available
            FROM slots
            WHERE slot_date = ? AND is_available = 1
            ORDER BY table_id,
                     CAST(substr(time, 1, instr(time, '-') - 1) AS INTEGER),
                     time
            """;

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, selectedDate.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    slots.add(new Slot(
                            rs.getInt("id"),
                            rs.getInt("table_id"),
                            rs.getString("day"),
                            rs.getString("slot_date"),
                            rs.getString("time"),
                            rs.getInt("is_available") == 1
                    ));
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error fetching slots", e);
        }
        return slots;
    }

    public static boolean checkLogin(String cmsId, String password) {
        processLifecycleMaintenance();
        String sql = "SELECT 1 FROM players WHERE cms_id = ? AND password = ?";

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);
            stmt.setString(2, password);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Login check failed", e);
            return false;
        }
    }

    public static boolean registerPlayer(String name, String cmsId, String email, String password) {
        return registerPlayer(name, cmsId, email, password, null);
    }

    public static boolean registerPlayer(String name, String cmsId, String email, String password, String referredByCmsId) {
        String referral = normalizeOptionalText(referredByCmsId);

        if (referral != null) {
            if (cmsId.equals(referral)) {
                return false;
            }
            if (!playerExists(referral)) {
                return false;
            }
        }

        String sql = """
            INSERT INTO players (cms_id, name, email, password, weekly_credits, penalty_count, user_role, referred_by_cms_id, elo_rating)
            VALUES (?, ?, ?, ?, ?, ?, 'PLAYER', ?, ?)
            """;

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);
            stmt.setString(2, name);
            stmt.setString(3, email);
            stmt.setString(4, password);
            stmt.setInt(5, DEFAULT_WEEKLY_CREDITS);
            stmt.setInt(6, 0);
            stmt.setString(7, referral);
            stmt.setInt(8, DEFAULT_ELO);
            stmt.executeUpdate();
            return true;
        } catch (SQLException e) {
            LOGGER.log(Level.INFO, "Registration failed: {0}", e.getMessage());
            return false;
        }
    }

    private static boolean playerExists(String cmsId) {
        String sql = "SELECT 1 FROM players WHERE cms_id = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error checking player existence", e);
            return false;
        }
    }

    public static Player getPlayerById(String cmsId) {
        String sql = "SELECT * FROM players WHERE cms_id = ?";

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);

            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                String role = rs.getString("user_role");
                if (role == null || role.trim().isEmpty()) {
                    role = "PLAYER";
                }

                return new Player(
                        rs.getString("cms_id"),
                        rs.getString("name"),
                        rs.getString("email"),
                        rs.getInt("weekly_credits"),
                        rs.getInt("penalty_count"),
                        role,
                        rs.getString("referred_by_cms_id")
                );
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error fetching player", e);
            return null;
        }
    }

    public static boolean isAdmin(String cmsId) {
        String sql = "SELECT user_role FROM players WHERE cms_id = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() && "ADMIN".equalsIgnoreCase(rs.getString("user_role"));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Role check failed", e);
            return false;
        }
    }

    public static boolean deductCredit(String cmsId) {
        String sql = "UPDATE players SET weekly_credits = weekly_credits - 1 WHERE cms_id = ? AND weekly_credits > 0";

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);
            return stmt.executeUpdate() > 0;
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error deducting credit", e);
            return false;
        }
    }

    public static BookingResult bookSlotWithCredit(String cmsId, int slotId, String matchType) {
        String normalizedType = normalizeMatchType(matchType);
        if (normalizedType == null) {
            return BookingResult.fail("Invalid match type.");
        }

        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try {
                BookingValidation validation = validateBooking(conn, cmsId, slotId, normalizedType);
                if (!validation.success) {
                    conn.rollback();
                    return BookingResult.fail(validation.message);
                }

                String insertSql = """
                    INSERT INTO bookings (cms_id, slot_id, match_type, status, booked_for_start_at, booked_for_end_at, penalty_applied)
                    VALUES (?, ?, ?, ?, ?, ?, 0)
                    """;

                try (PreparedStatement insertStmt = conn.prepareStatement(insertSql)) {
                    insertStmt.setString(1, cmsId);
                    insertStmt.setInt(2, slotId);
                    insertStmt.setString(3, normalizedType);
                    insertStmt.setString(4, STATUS_BOOKED);
                    insertStmt.setString(5, validation.range.startAt);
                    insertStmt.setString(6, validation.range.endAt);
                    insertStmt.executeUpdate();
                }

                try (PreparedStatement creditStmt = conn.prepareStatement(
                        "UPDATE players SET weekly_credits = weekly_credits - 1 WHERE cms_id = ? AND weekly_credits > 0")) {
                    creditStmt.setString(1, cmsId);
                    if (creditStmt.executeUpdate() != 1) {
                        conn.rollback();
                        return BookingResult.fail("No credits remaining.");
                    }
                }

                conn.commit();
                return BookingResult.success("Booking confirmed.");
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error booking slot", e);
            return BookingResult.fail("Could not complete booking.");
        }
    }

    public static boolean bookSlot(String cmsId, int slotId, String matchType) {
        return bookSlotWithCredit(cmsId, slotId, matchType).success;
    }

    private static BookingValidation validateBooking(Connection conn, String cmsId, int slotId, String matchType) throws SQLException {
        String playerSql = "SELECT weekly_credits FROM players WHERE cms_id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(playerSql)) {
            stmt.setString(1, cmsId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return BookingValidation.fail("Player not found.");
                }
                if (rs.getInt("weekly_credits") <= 0) {
                    return BookingValidation.fail("No credits remaining.");
                }
            }
        }

        String slotSql = "SELECT slot_date, time FROM slots WHERE id = ?";
        DateTimeRange range;
        try (PreparedStatement stmt = conn.prepareStatement(slotSql)) {
            stmt.setInt(1, slotId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return BookingValidation.fail("Slot not found.");
                }
                range = resolveSlotDateTimeRangeFromDate(rs.getString("slot_date"), rs.getString("time"));
            }
        }

        LocalDateTime endAt = LocalDateTime.parse(range.endAt, DB_DATE_TIME_FORMAT);
        if (LocalDateTime.now().isAfter(endAt)) {
            return BookingValidation.fail("Slot already ended.");
        }

        if (hasPlayerAlreadyBooked(conn, slotId, cmsId)) {
            return BookingValidation.fail("You already booked this slot.");
        }

        String existingType = getSlotMatchType(conn, slotId);
        if (existingType != null && !existingType.equalsIgnoreCase(matchType)) {
            return BookingValidation.fail("Slot already started as " + existingType + ".");
        }

        int cap = "Singles".equalsIgnoreCase(matchType) ? 2 : 4;
        int count = getBookingCount(conn, slotId, matchType);
        if (count >= cap) {
            return BookingValidation.fail("This slot is full for " + matchType + ".");
        }

        return BookingValidation.success(range);
    }

    public static int getBookingCount(int slotId, String matchType) {
        try (Connection conn = getConnection()) {
            return getBookingCount(conn, slotId, matchType);
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error counting bookings", e);
            return 0;
        }
    }

    private static int getBookingCount(Connection conn, int slotId, String matchType) throws SQLException {
        String sql = "SELECT COUNT(*) FROM bookings WHERE slot_id = ? AND match_type = ? AND status = ?";

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, slotId);
            stmt.setString(2, normalizeMatchType(matchType));
            stmt.setString(3, STATUS_BOOKED);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public static String getSlotMatchType(int slotId) {
        try (Connection conn = getConnection()) {
            return getSlotMatchType(conn, slotId);
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error getting slot match type", e);
            return null;
        }
    }

    private static String getSlotMatchType(Connection conn, int slotId) throws SQLException {
        String sql = "SELECT match_type FROM bookings WHERE slot_id = ? AND status = ? ORDER BY id LIMIT 1";

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, slotId);
            stmt.setString(2, STATUS_BOOKED);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getString("match_type") : null;
            }
        }
    }

    public static boolean hasCapacityForMatchType(int slotId, String matchType) {
        String normalizedType = normalizeMatchType(matchType);
        if (normalizedType == null) {
            return false;
        }

        String existingType = getSlotMatchType(slotId);
        if (existingType != null && !existingType.equalsIgnoreCase(normalizedType)) {
            return false;
        }

        int cap = "Singles".equalsIgnoreCase(normalizedType) ? 2 : 4;
        return getBookingCount(slotId, normalizedType) < cap;
    }

    public static boolean hasPlayerAlreadyBooked(int slotId, String cmsId) {
        try (Connection conn = getConnection()) {
            return hasPlayerAlreadyBooked(conn, slotId, cmsId);
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error checking duplicate booking", e);
            return false;
        }
    }

    private static boolean hasPlayerAlreadyBooked(Connection conn, int slotId, String cmsId) throws SQLException {
        String sql = "SELECT 1 FROM bookings WHERE slot_id = ? AND cms_id = ? AND status = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, slotId);
            stmt.setString(2, cmsId);
            stmt.setString(3, STATUS_BOOKED);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    public static boolean saveSinglesResult(int slotId, String winnerCmsId) {
        return saveResultInternal(slotId, "Singles", winnerCmsId, null).success;
    }

    public static boolean saveDoublesResult(int slotId, String winnerCmsId1, String winnerCmsId2) {
        return saveResultInternal(slotId, "Doubles", winnerCmsId1, winnerCmsId2).success;
    }

    public static OperationResult saveResultInternal(int slotId, String matchType, String winnerCmsId1, String winnerCmsId2) {
        String normalizedType = normalizeMatchType(matchType);
        if (normalizedType == null) {
            return OperationResult.fail("Unsupported match type.");
        }

        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try {
                String liveType = getSlotMatchType(conn, slotId);
                if (liveType == null || !normalizedType.equalsIgnoreCase(liveType)) {
                    conn.rollback();
                    return OperationResult.fail("Slot does not have an active " + normalizedType + " booking.");
                }

                DateTimeRange resultWindow = getResultEntryWindow(conn, slotId);
                LocalDateTime now = LocalDateTime.now();
                if (resultWindow == null) {
                    conn.rollback();
                    return OperationResult.fail("Result entry window is unavailable for this slot.");
                }
                if (!isWithinResultEntryWindow(now, parseDateTime(resultWindow.startAt), parseDateTime(resultWindow.endAt))) {
                    conn.rollback();
                    return OperationResult.fail("Match result can be entered during the slot and up to 30 minutes after it ends.");
                }

                List<SlotParticipant> participants = getBookedParticipantsForSlot(conn, slotId);
                Set<String> participantIds = new HashSet<>();
                for (SlotParticipant participant : participants) {
                    participantIds.add(participant.getCmsId());
                }

                List<String> winners = new ArrayList<>();
                if (winnerCmsId1 != null) {
                    winners.add(winnerCmsId1);
                }
                if (winnerCmsId2 != null) {
                    winners.add(winnerCmsId2);
                }

                String validationError = validateResultSelection(normalizedType, participants.size(), participantIds, winners);
                if (validationError != null) {
                    conn.rollback();
                    return OperationResult.fail(validationError);
                }

                String insertMatchSql = "INSERT INTO matches (slot_id, match_type, winner_cms, played_at) VALUES (?, ?, ?, ?)";
                int matchId;
                String nowText = now.format(DB_DATE_TIME_FORMAT);

                try (PreparedStatement stmt = conn.prepareStatement(insertMatchSql, Statement.RETURN_GENERATED_KEYS)) {
                    stmt.setInt(1, slotId);
                    stmt.setString(2, normalizedType);
                    stmt.setString(3, winnerCmsId1);
                    stmt.setString(4, nowText);
                    stmt.executeUpdate();

                    try (ResultSet keys = stmt.getGeneratedKeys()) {
                        if (!keys.next()) {
                            conn.rollback();
                            return OperationResult.fail("Could not create match record.");
                        }
                        matchId = keys.getInt(1);
                    }
                }

                List<String> losers = new ArrayList<>();
                for (SlotParticipant participant : participants) {
                    if (!winners.contains(participant.getCmsId())) {
                        losers.add(participant.getCmsId());
                    }
                }

                String insertMatchPlayerSql = "INSERT INTO match_players (match_id, cms_id, score, result) VALUES (?, ?, 0, ?)";
                try (PreparedStatement stmt = conn.prepareStatement(insertMatchPlayerSql)) {
                    for (String winner : winners) {
                        stmt.setInt(1, matchId);
                        stmt.setString(2, winner);
                        stmt.setString(3, "WINNER");
                        stmt.addBatch();
                    }
                    for (String loser : losers) {
                        stmt.setInt(1, matchId);
                        stmt.setString(2, loser);
                        stmt.setString(3, "LOSER");
                        stmt.addBatch();
                    }
                    stmt.executeBatch();
                }

                try (PreparedStatement stmt = conn.prepareStatement(
                        "UPDATE bookings SET status = ? WHERE slot_id = ? AND status = ?")) {
                    stmt.setString(1, STATUS_COMPLETED);
                    stmt.setInt(2, slotId);
                    stmt.setString(3, STATUS_BOOKED);
                    stmt.executeUpdate();
                }

                applyEloUpdates(conn, normalizedType, winners, losers);

                conn.commit();
                return OperationResult.success("Result saved successfully.");
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error saving result", e);
            return OperationResult.fail("Could not save result.");
        }
    }

    private static String validateResultSelection(String matchType, int participantCount, Set<String> participants, List<String> winners) {
        if ("Singles".equalsIgnoreCase(matchType)) {
            if (participantCount != 2) {
                return "Singles requires exactly 2 participants.";
            }
            if (winners.size() != 1) {
                return "Singles requires exactly 1 winner.";
            }
        } else if ("Doubles".equalsIgnoreCase(matchType)) {
            if (participantCount != 4) {
                return "Doubles requires exactly 4 participants.";
            }
            if (winners.size() != 2) {
                return "Doubles requires exactly 2 winners.";
            }
            if (winners.get(0).equals(winners.get(1))) {
                return "Please select two different winners.";
            }
        }

        for (String winner : winners) {
            if (!participants.contains(winner)) {
                return "Winner must be one of booked players.";
            }
        }

        return null;
    }

    private static void applyEloUpdates(Connection conn, String matchType, List<String> winners, List<String> losers) throws SQLException {
        Map<String, Integer> ratings = fetchRatings(conn, winners, losers);
        Map<String, Integer> updated = new HashMap<>(ratings);

        if ("Singles".equalsIgnoreCase(matchType)) {
            String w = winners.get(0);
            String l = losers.get(0);
            int rw = ratings.get(w);
            int rl = ratings.get(l);

            double ew = expectedScore(rw, rl);
            double el = expectedScore(rl, rw);

            updated.put(w, clampElo((int) Math.round(rw + 24 * (1.0 - ew))));
            updated.put(l, clampElo((int) Math.round(rl + 24 * (0.0 - el))));
        } else {
            int winnerAvg = averageRating(ratings, winners);
            int loserAvg = averageRating(ratings, losers);
            double ew = expectedScore(winnerAvg, loserAvg);
            double el = expectedScore(loserAvg, winnerAvg);

            for (String w : winners) {
                int rw = ratings.get(w);
                updated.put(w, clampElo((int) Math.round(rw + 16 * (1.0 - ew))));
            }
            for (String l : losers) {
                int rl = ratings.get(l);
                updated.put(l, clampElo((int) Math.round(rl + 16 * (0.0 - el))));
            }
        }

        try (PreparedStatement stmt = conn.prepareStatement("UPDATE players SET elo_rating = ? WHERE cms_id = ?")) {
            for (Map.Entry<String, Integer> entry : updated.entrySet()) {
                stmt.setInt(1, entry.getValue());
                stmt.setString(2, entry.getKey());
                stmt.addBatch();
            }
            stmt.executeBatch();
        }
    }

    private static Map<String, Integer> fetchRatings(Connection conn, List<String> winners, List<String> losers) throws SQLException {
        Map<String, Integer> ratings = new HashMap<>();
        List<String> all = new ArrayList<>(winners);
        all.addAll(losers);

        String sql = "SELECT cms_id, COALESCE(elo_rating, ?) AS elo_rating FROM players WHERE cms_id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            for (String cmsId : all) {
                stmt.setInt(1, DEFAULT_ELO);
                stmt.setString(2, cmsId);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        ratings.put(cmsId, rs.getInt("elo_rating"));
                    }
                }
            }
        }

        return ratings;
    }

    private static int averageRating(Map<String, Integer> ratings, List<String> cmsIds) {
        int total = 0;
        for (String cmsId : cmsIds) {
            total += ratings.get(cmsId);
        }
        return total / cmsIds.size();
    }

    private static double expectedScore(int ratingA, int ratingB) {
        return 1.0 / (1.0 + Math.pow(10, (ratingB - ratingA) / 400.0));
    }

    private static int clampElo(int value) {
        return Math.max(ELO_MIN, value);
    }

    public static List<SlotParticipant> getBookedParticipantsForSlot(int slotId) {
        try (Connection conn = getConnection()) {
            return getBookedParticipantsForSlot(conn, slotId);
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error fetching slot participants", e);
            return Collections.emptyList();
        }
    }

    private static List<SlotParticipant> getBookedParticipantsForSlot(Connection conn, int slotId) throws SQLException {
        List<SlotParticipant> participants = new ArrayList<>();
        String sql = """
            SELECT p.cms_id, p.name
            FROM players p
            JOIN bookings b ON p.cms_id = b.cms_id
            WHERE b.slot_id = ? AND b.status = ?
            ORDER BY b.id
            """;

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, slotId);
            stmt.setString(2, STATUS_BOOKED);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    participants.add(new SlotParticipant(
                            rs.getString("cms_id"),
                            rs.getString("name")
                    ));
                }
            }
        }
        return participants;
    }

    public static List<Slot> getEligibleSlotsForResultEntry(String cmsId) {
        processLifecycleMaintenance();

        List<Slot> slots = new ArrayList<>();
        Set<Integer> seenSlotIds = new HashSet<>();
        boolean admin = isAdmin(cmsId);

        String sql = admin
                ? """
                    SELECT s.id, s.table_id, s.day, s.slot_date, s.time, s.is_available,
                           b.match_type, b.booked_for_start_at, b.booked_for_end_at
                    FROM slots s
                    JOIN bookings b ON s.id = b.slot_id
                    WHERE b.status = ?
                    ORDER BY b.booked_for_start_at DESC
                    """
                : """
                    SELECT s.id, s.table_id, s.day, s.slot_date, s.time, s.is_available,
                           b.match_type, b.booked_for_start_at, b.booked_for_end_at
                    FROM slots s
                    JOIN bookings b ON s.id = b.slot_id
                    WHERE b.status = ? AND b.cms_id = ?
                    ORDER BY b.booked_for_start_at DESC
                    """;

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, STATUS_BOOKED);
            if (!admin) {
                stmt.setString(2, cmsId);
            }

            LocalDateTime now = LocalDateTime.now();
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    int slotId = rs.getInt("id");
                    if (seenSlotIds.contains(slotId)) {
                        continue;
                    }

                    LocalDateTime startAt = parseDateTime(rs.getString("booked_for_start_at"));
                    LocalDateTime endAt = parseDateTime(rs.getString("booked_for_end_at"));
                    String matchType = rs.getString("match_type");

                    if (!isWithinResultEntryWindow(now, startAt, endAt)) {
                        continue;
                    }
                    if (!isParticipantCountComplete(conn, slotId, matchType)) {
                        continue;
                    }
                    if (slotHasMatch(conn, slotId)) {
                        continue;
                    }

                    slots.add(new Slot(
                            slotId,
                            rs.getInt("table_id"),
                            rs.getString("day"),
                            rs.getString("slot_date"),
                            rs.getString("time"),
                            rs.getInt("is_available") == 1
                    ));
                    seenSlotIds.add(slotId);
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error fetching eligible slots", e);
        }

        return slots;
    }

    private static boolean slotHasMatch(Connection conn, int slotId) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement("SELECT 1 FROM matches WHERE slot_id = ? LIMIT 1")) {
            stmt.setInt(1, slotId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static boolean isParticipantCountComplete(Connection conn, int slotId, String matchType) throws SQLException {
        int count = getBookingCount(conn, slotId, matchType);
        if ("Singles".equalsIgnoreCase(matchType)) {
            return count == 2;
        }
        if ("Doubles".equalsIgnoreCase(matchType)) {
            return count == 4;
        }
        return false;
    }

    public static void processLifecycleMaintenance() {
        try (Connection conn = getConnection()) {
            resetWeeklyCreditsIfNeeded(conn);
            processExpiredBookings(conn);
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Lifecycle maintenance failed", e);
        }
    }

    public static void processExpiredBookings() {
        try (Connection conn = getConnection()) {
            processExpiredBookings(conn);
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error processing expired bookings", e);
        }
    }

    private static void processExpiredBookings(Connection conn) throws SQLException {
        String sql = """
            SELECT id, cms_id, slot_id, match_type, booked_for_start_at, booked_for_end_at, IFNULL(penalty_applied, 0) AS penalty_applied
            FROM bookings
            WHERE status = ?
            ORDER BY slot_id, id
            """;

        boolean previousAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);

        try {
            Map<String, List<BookingRecord>> groups = new HashMap<>();
            LocalDateTime now = LocalDateTime.now();

            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, STATUS_BOOKED);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        BookingRecord record = new BookingRecord(
                                rs.getInt("id"),
                                rs.getString("cms_id"),
                                rs.getInt("slot_id"),
                                rs.getString("match_type"),
                                parseDateTime(rs.getString("booked_for_start_at")),
                                parseDateTime(rs.getString("booked_for_end_at")),
                                rs.getInt("penalty_applied") == 1
                        );

                        if (record.endAt == null || now.isBefore(record.endAt.plusMinutes(RESULT_ENTRY_GRACE_MINUTES))) {
                            continue;
                        }
                        if (slotHasMatch(conn, record.slotId)) {
                            continue;
                        }

                        String key = record.slotId + "::" + record.matchType;
                        groups.computeIfAbsent(key, k -> new ArrayList<>()).add(record);
                    }
                }
            }

            for (List<BookingRecord> group : groups.values()) {
                if (group.isEmpty()) {
                    continue;
                }
                String type = normalizeMatchType(group.get(0).matchType);
                int required = "Singles".equalsIgnoreCase(type) ? 2 : 4;
                if (group.size() == required) {
                    markNoShowWithPenalty(conn, group);
                } else {
                    markIncomplete(conn, group);
                }
            }

            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(previousAutoCommit);
        }
    }

    private static void markNoShowWithPenalty(Connection conn, List<BookingRecord> records) throws SQLException {
        String updateBookingSql = "UPDATE bookings SET status = ?, penalty_applied = 1 WHERE id = ? AND status = ?";
        String incPenaltySql = "UPDATE players SET penalty_count = penalty_count + 1 WHERE cms_id = ?";
        String logSql = """
            INSERT OR IGNORE INTO penalty_logs (cms_id, booking_id, slot_id, date, reason)
            VALUES (?, ?, ?, ?, ?)
            """;

        String nowText = LocalDateTime.now().format(DB_DATE_TIME_FORMAT);

        try (PreparedStatement bookingStmt = conn.prepareStatement(updateBookingSql);
             PreparedStatement penaltyStmt = conn.prepareStatement(incPenaltySql);
             PreparedStatement logStmt = conn.prepareStatement(logSql)) {

            for (BookingRecord record : records) {
                bookingStmt.setString(1, STATUS_NO_SHOW);
                bookingStmt.setInt(2, record.id);
                bookingStmt.setString(3, STATUS_BOOKED);
                int updated = bookingStmt.executeUpdate();

                if (updated != 1) {
                    continue;
                }

                if (!record.penaltyApplied) {
                    penaltyStmt.setString(1, record.cmsId);
                    penaltyStmt.executeUpdate();
                }

                logStmt.setString(1, record.cmsId);
                logStmt.setInt(2, record.id);
                logStmt.setInt(3, record.slotId);
                logStmt.setString(4, nowText);
                logStmt.setString(5, "Auto no-show: no result entered in grace window");
                logStmt.executeUpdate();
            }
        }
    }

    private static void markIncomplete(Connection conn, List<BookingRecord> records) throws SQLException {
        String sql = "UPDATE bookings SET status = ? WHERE id = ? AND status = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            for (BookingRecord record : records) {
                stmt.setString(1, STATUS_CANCELLED_INCOMPLETE);
                stmt.setInt(2, record.id);
                stmt.setString(3, STATUS_BOOKED);
                stmt.addBatch();
            }
            stmt.executeBatch();
        }
    }

    public static boolean runPenaltySweepAsAdmin(String cmsId) {
        if (!isAdmin(cmsId)) {
            return false;
        }
        processExpiredBookings();
        return true;
    }

    public static void resetWeeklyCreditsIfNeeded() {
        try (Connection conn = getConnection()) {
            resetWeeklyCreditsIfNeeded(conn);
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Weekly credit reset failed", e);
        }
    }

    private static void resetWeeklyCreditsIfNeeded(Connection conn) throws SQLException {
        String weekKey = getCurrentWeekKey();
        String sql = """
            UPDATE players
            SET weekly_credits = MAX(0, ? - COALESCE(penalty_count, 0)),
                penalty_count = 0,
                last_credit_reset_week = ?
            WHERE last_credit_reset_week IS NULL OR last_credit_reset_week <> ?
            """;

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, DEFAULT_WEEKLY_CREDITS);
            stmt.setString(2, weekKey);
            stmt.setString(3, weekKey);
            stmt.executeUpdate();
        }
    }

    private static String getCurrentWeekKey() {
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return monday.toString();
    }

    public static List<String> suggestPairingsForSlot(int slotId) {
        String matchType = getSlotMatchType(slotId);
        if (matchType == null) {
            return Collections.singletonList("No active booking found for this slot.");
        }

        List<SlotParticipant> participants = new ArrayList<>(getBookedParticipantsForSlot(slotId));
        Collections.shuffle(participants, ThreadLocalRandom.current());

        List<String> lines = new ArrayList<>();
        if ("Singles".equalsIgnoreCase(matchType)) {
            if (participants.size() != 2) {
                return Collections.singletonList("Singles needs exactly 2 players.");
            }
            lines.add("Singles pairing:");
            lines.add(participants.get(0).getDisplayText() + " vs " + participants.get(1).getDisplayText());
            return lines;
        }

        if ("Doubles".equalsIgnoreCase(matchType)) {
            if (participants.size() != 4) {
                return Collections.singletonList("Doubles needs exactly 4 players.");
            }
            lines.add("Team A: " + participants.get(0).getDisplayText() + " + " + participants.get(1).getDisplayText());
            lines.add("Team B: " + participants.get(2).getDisplayText() + " + " + participants.get(3).getDisplayText());
            return lines;
        }

        return Collections.singletonList("Unsupported match type.");
    }

    @Deprecated
    public static List<String> randomizePairingsForSlot(int slotId) {
        return suggestPairingsForSlot(slotId);
    }

    public static List<PlayerStats> getLeaderboard() {
        List<PlayerStats> stats = new ArrayList<>();
        String sql = """
            SELECT p.name,
                   p.cms_id,
                   COALESCE(SUM(CASE WHEN mp.result = 'WINNER' THEN 1 ELSE 0 END), 0) AS wins,
                   COALESCE(SUM(CASE WHEN mp.result = 'LOSER' THEN 1 ELSE 0 END), 0) AS losses,
                   COALESCE((SELECT COUNT(*) FROM bookings b WHERE b.cms_id = p.cms_id AND b.status = 'no_show'), 0) AS no_shows,
                   COALESCE(p.elo_rating, 1000) AS elo_rating
            FROM players p
            LEFT JOIN match_players mp ON p.cms_id = mp.cms_id
            GROUP BY p.cms_id, p.name, p.elo_rating
            """;

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                stats.add(new PlayerStats(
                        rs.getString("name"),
                        rs.getString("cms_id"),
                        rs.getInt("wins"),
                        rs.getInt("losses"),
                        rs.getInt("no_shows"),
                        rs.getInt("elo_rating")
                ));
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error fetching leaderboard", e);
        }

        stats.sort(
                Comparator.comparingInt((PlayerStats s) -> s.rankingScore).reversed()
                        .thenComparing(Comparator.comparingDouble((PlayerStats s) -> s.winRate).reversed())
                        .thenComparing(Comparator.comparingInt((PlayerStats s) -> s.matchesPlayed).reversed())
                        .thenComparing(Comparator.comparingInt((PlayerStats s) -> s.eloRating).reversed())
                        .thenComparing(s -> s.name, String.CASE_INSENSITIVE_ORDER)
        );

        return stats;
    }

    public static List<HistoryEntry> getPlayerHistory(String cmsId) {
        List<HistoryEntry> history = new ArrayList<>();

        String matchSql = """
            SELECT m.played_at AS happened_at,
                   'MATCH' AS category,
                   (CASE WHEN mp.result = 'WINNER' THEN 'Win' ELSE 'Loss' END) || ' | ' || m.match_type AS details
            FROM match_players mp
            JOIN matches m ON m.id = mp.match_id
            WHERE mp.cms_id = ?
            """;

        String penaltySql = """
            SELECT date AS happened_at,
                   'PENALTY' AS category,
                   reason AS details
            FROM penalty_logs
            WHERE cms_id = ?
            """;

        try (Connection conn = getConnection()) {
            try (PreparedStatement stmt = conn.prepareStatement(matchSql)) {
                stmt.setString(1, cmsId);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        history.add(new HistoryEntry(
                                rs.getString("happened_at"),
                                rs.getString("category"),
                                rs.getString("details")
                        ));
                    }
                }
            }

            try (PreparedStatement stmt = conn.prepareStatement(penaltySql)) {
                stmt.setString(1, cmsId);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        history.add(new HistoryEntry(
                                rs.getString("happened_at"),
                                rs.getString("category"),
                                rs.getString("details")
                        ));
                    }
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error fetching player history", e);
        }

        history.sort((a, b) -> b.happenedAt.compareTo(a.happenedAt));
        return history;
    }

    public static boolean setAvailableToPlayNow(String cmsId, boolean available) {
        String sql = """
            INSERT INTO live_availability (cms_id, is_available, updated_at, expires_at)
            VALUES (?, ?, ?, ?)
            ON CONFLICT(cms_id) DO UPDATE SET
                is_available = excluded.is_available,
                updated_at = excluded.updated_at,
                expires_at = excluded.expires_at
            """;

        LocalDateTime now = LocalDateTime.now();
        String nowText = now.format(DB_DATE_TIME_FORMAT);
        String expiryText = (available ? now.plusMinutes(10) : now).format(DB_DATE_TIME_FORMAT);

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);
            stmt.setInt(2, available ? 1 : 0);
            stmt.setString(3, nowText);
            stmt.setString(4, expiryText);
            return stmt.executeUpdate() > 0;
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to update live availability", e);
            return false;
        }
    }

    public static boolean isAvailableToPlayNow(String cmsId) {
        String sql = """
            SELECT 1
            FROM live_availability
            WHERE cms_id = ?
              AND is_available = 1
              AND datetime(expires_at) >= datetime('now', 'localtime')
            """;

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to check availability", e);
            return false;
        }
    }

    public static List<LiveAvailablePlayer> getLiveAvailablePlayers(String requesterCmsId) {
        List<LiveAvailablePlayer> players = new ArrayList<>();
        String sql = """
            SELECT p.cms_id, p.name, COALESCE(p.elo_rating, 1000) AS elo_rating, la.updated_at
            FROM live_availability la
            JOIN players p ON p.cms_id = la.cms_id
            WHERE la.is_available = 1
              AND datetime(la.expires_at) >= datetime('now', 'localtime')
              AND la.cms_id <> ?
            ORDER BY p.elo_rating DESC, p.name ASC
            """;

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, requesterCmsId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    players.add(new LiveAvailablePlayer(
                        rs.getString("cms_id"),
                        rs.getString("name"),
                        rs.getInt("elo_rating"),
                        rs.getString("updated_at")
                    ));
                }
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Failed to fetch live availability list", e);
        }

        return players;
    }

    public static OperationResult quickMatchSinglesNow(String requesterCmsId, String opponentCmsId) {
        if (requesterCmsId == null || opponentCmsId == null || requesterCmsId.equals(opponentCmsId)) {
            return OperationResult.fail("Invalid player selection.");
        }

        ensureSlotsForWeek(LocalDate.now());
        ensureSlotsForWeek(LocalDate.now().plusWeeks(1));

        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try {
                if (!hasSufficientCredits(conn, requesterCmsId, opponentCmsId)) {
                    conn.rollback();
                    return OperationResult.fail("One or both players do not have weekly credits.");
                }

                if (!areBothLiveAvailable(conn, requesterCmsId, opponentCmsId)) {
                    conn.rollback();
                    return OperationResult.fail("One or both players are no longer available.");
                }

                SlotCandidate slot = findNearestFreeSinglesSlot(conn);
                if (slot == null) {
                    conn.rollback();
                    return OperationResult.fail("No free upcoming singles slot found.");
                }

                insertSinglesBooking(conn, requesterCmsId, slot);
                insertSinglesBooking(conn, opponentCmsId, slot);

                if (!deductCreditsForBoth(conn, requesterCmsId, opponentCmsId)) {
                    conn.rollback();
                    return OperationResult.fail("Could not deduct credits for both players.");
                }

                setAvailabilityOff(conn, requesterCmsId);
                setAvailabilityOff(conn, opponentCmsId);

                conn.commit();
                return OperationResult.success("Booked singles for both players at " + slot.slotDate + " " + slot.time + ".");
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Quick match singles failed", e);
            return OperationResult.fail("Quick match failed due to a database error.");
        }
    }

    private static boolean hasSufficientCredits(Connection conn, String cmsId1, String cmsId2) throws SQLException {
        String sql = "SELECT cms_id, weekly_credits FROM players WHERE cms_id IN (?, ?)";
        int found = 0;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId1);
            stmt.setString(2, cmsId2);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    found++;
                    if (rs.getInt("weekly_credits") <= 0) {
                        return false;
                    }
                }
            }
        }
        return found == 2;
    }

    private static boolean areBothLiveAvailable(Connection conn, String cmsId1, String cmsId2) throws SQLException {
        String sql = """
            SELECT COUNT(*)
            FROM live_availability
            WHERE cms_id IN (?, ?)
              AND is_available = 1
              AND datetime(expires_at) >= datetime('now', 'localtime')
            """;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId1);
            stmt.setString(2, cmsId2);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() && rs.getInt(1) == 2;
            }
        }
    }

    private static SlotCandidate findNearestFreeSinglesSlot(Connection conn) throws SQLException {
        String sql = """
            SELECT id, slot_date, time
            FROM slots
            WHERE slot_date >= ?
            ORDER BY slot_date ASC, table_id ASC
            """;

        LocalDateTime now = LocalDateTime.now();
        SlotCandidate best = null;

        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, LocalDate.now().toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String slotDate = rs.getString("slot_date");
                    String time = rs.getString("time");
                    DateTimeRange range = resolveSlotDateTimeRangeFromDate(slotDate, time);
                    LocalDateTime start = LocalDateTime.parse(range.startAt, DB_DATE_TIME_FORMAT);
                    if (start.isBefore(now)) {
                        continue;
                    }

                    int slotId = rs.getInt("id");
                    if (getBookedCountForAnyType(conn, slotId) > 0) {
                        continue;
                    }

                    SlotCandidate candidate = new SlotCandidate(slotId, slotDate, time, range.startAt, range.endAt, start);
                    if (best == null || candidate.startAt.isBefore(best.startAt)) {
                        best = candidate;
                    }
                }
            }
        }

        return best;
    }

    private static int getBookedCountForAnyType(Connection conn, int slotId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM bookings WHERE slot_id = ? AND status = ?";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, slotId);
            stmt.setString(2, STATUS_BOOKED);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private static void insertSinglesBooking(Connection conn, String cmsId, SlotCandidate slot) throws SQLException {
        String sql = """
            INSERT INTO bookings (cms_id, slot_id, match_type, status, booked_for_start_at, booked_for_end_at, penalty_applied)
            VALUES (?, ?, 'Singles', ?, ?, ?, 0)
            """;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);
            stmt.setInt(2, slot.slotId);
            stmt.setString(3, STATUS_BOOKED);
            stmt.setString(4, slot.startAtText);
            stmt.setString(5, slot.endAtText);
            stmt.executeUpdate();
        }
    }

    private static boolean deductCreditsForBoth(Connection conn, String cmsId1, String cmsId2) throws SQLException {
        String sql = "UPDATE players SET weekly_credits = weekly_credits - 1 WHERE cms_id = ? AND weekly_credits > 0";
        int updated = 0;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId1);
            updated += stmt.executeUpdate();
            stmt.setString(1, cmsId2);
            updated += stmt.executeUpdate();
        }
        return updated == 2;
    }

    private static void setAvailabilityOff(Connection conn, String cmsId) throws SQLException {
        String sql = """
            INSERT INTO live_availability (cms_id, is_available, updated_at, expires_at)
            VALUES (?, 0, ?, ?)
            ON CONFLICT(cms_id) DO UPDATE SET
              is_available = 0,
              updated_at = excluded.updated_at,
              expires_at = excluded.expires_at
            """;
        String nowText = LocalDateTime.now().format(DB_DATE_TIME_FORMAT);
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cmsId);
            stmt.setString(2, nowText);
            stmt.setString(3, nowText);
            stmt.executeUpdate();
        }
    }

    private static DateTimeRange resolveSlotDateTimeRangeFromDate(String slotDateText, String timeRangeText) {
        String[] parts = timeRangeText.split("-");
        LocalTime startTime = LocalTime.parse(parts[0].trim(), SLOT_TIME_FORMAT);
        LocalTime endTime = LocalTime.parse(parts[1].trim(), SLOT_TIME_FORMAT);

        LocalDate slotDate = LocalDate.parse(slotDateText.trim());
        LocalDateTime startAt = LocalDateTime.of(slotDate, startTime);
        LocalDateTime endAt = LocalDateTime.of(slotDate, endTime);

        return new DateTimeRange(startAt.format(DB_DATE_TIME_FORMAT), endAt.format(DB_DATE_TIME_FORMAT));
    }

    private static LocalDateTime parseDateTime(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value, DB_DATE_TIME_FORMAT);
        } catch (Exception e) {
            return null;
        }
    }

    private static DateTimeRange getResultEntryWindow(Connection conn, int slotId) throws SQLException {
        String bookingSql = """
            SELECT booked_for_start_at, booked_for_end_at
            FROM bookings
            WHERE slot_id = ? AND status = ?
            ORDER BY id
            LIMIT 1
            """;

        try (PreparedStatement stmt = conn.prepareStatement(bookingSql)) {
            stmt.setInt(1, slotId);
            stmt.setString(2, STATUS_BOOKED);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    String startAt = rs.getString("booked_for_start_at");
                    String endAt = rs.getString("booked_for_end_at");
                    if (parseDateTime(startAt) != null && parseDateTime(endAt) != null) {
                        return new DateTimeRange(startAt, endAt);
                    }
                }
            }
        }

        String slotSql = "SELECT slot_date, time FROM slots WHERE id = ?";
        try (PreparedStatement stmt = conn.prepareStatement(slotSql)) {
            stmt.setInt(1, slotId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return resolveSlotDateTimeRangeFromDate(rs.getString("slot_date"), rs.getString("time"));
                }
            }
        }

        return null;
    }

    private static boolean isWithinResultEntryWindow(LocalDateTime now, LocalDateTime startAt, LocalDateTime endAt) {
        return now != null
                && startAt != null
                && endAt != null
                && !now.isBefore(startAt)
                && !now.isAfter(endAt.plusMinutes(RESULT_ENTRY_GRACE_MINUTES));
    }

    private static DayOfWeek parseDay(String dayRaw) {
        if (dayRaw == null || dayRaw.trim().isEmpty()) {
            return DayOfWeek.MONDAY;
        }
        try {
            return DayOfWeek.valueOf(dayRaw.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return DayOfWeek.MONDAY;
        }
    }

    private static String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String normalizeMatchType(String matchType) {
        if (matchType == null) {
            return null;
        }
        if ("singles".equalsIgnoreCase(matchType.trim())) {
            return "Singles";
        }
        if ("doubles".equalsIgnoreCase(matchType.trim())) {
            return "Doubles";
        }
        return null;
    }

    public static class SlotParticipant {
        private final String cmsId;
        private final String name;

        public SlotParticipant(String cmsId, String name) {
            this.cmsId = cmsId;
            this.name = name;
        }

        public String getCmsId() {
            return cmsId;
        }

        public String getName() {
            return name;
        }

        public String getDisplayText() {
            return name + " (" + cmsId + ")";
        }
    }

    public static class PlayerStats {
        public final String name;
        public final String cmsId;
        public final int wins;
        public final int losses;
        public final int noShows;
        public final int matchesPlayed;
        public final double winRate;
        public final int eloRating;
        public final int rankingScore;

        public PlayerStats(String name, String cmsId, int wins, int losses, int noShows, int eloRating) {
            this.name = name;
            this.cmsId = cmsId;
            this.wins = wins;
            this.losses = losses;
            this.noShows = noShows;
            this.matchesPlayed = wins + losses;
            this.winRate = this.matchesPlayed == 0 ? 0.0 : ((double) wins / this.matchesPlayed) * 100.0;
            this.eloRating = eloRating;
            this.rankingScore = (wins * 3) + losses - (noShows * 2);
        }
    }

    public static class BookingResult {
        public final boolean success;
        public final String message;

        private BookingResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }

        public static BookingResult success(String message) {
            return new BookingResult(true, message);
        }

        public static BookingResult fail(String message) {
            return new BookingResult(false, message);
        }
    }

    public static class OperationResult {
        public final boolean success;
        public final String message;

        private OperationResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }

        public static OperationResult success(String message) {
            return new OperationResult(true, message);
        }

        public static OperationResult fail(String message) {
            return new OperationResult(false, message);
        }
    }

    public static class HistoryEntry {
        public final String happenedAt;
        public final String category;
        public final String details;

        public HistoryEntry(String happenedAt, String category, String details) {
            this.happenedAt = happenedAt;
            this.category = category;
            this.details = details;
        }
    }

    public static class LiveAvailablePlayer {
        public final String cmsId;
        public final String name;
        public final int eloRating;
        public final String updatedAt;

        public LiveAvailablePlayer(String cmsId, String name, int eloRating, String updatedAt) {
            this.cmsId = cmsId;
            this.name = name;
            this.eloRating = eloRating;
            this.updatedAt = updatedAt;
        }
    }

    private static class DateTimeRange {
        private final String startAt;
        private final String endAt;

        private DateTimeRange(String startAt, String endAt) {
            this.startAt = startAt;
            this.endAt = endAt;
        }
    }

    private static class BookingValidation {
        private final boolean success;
        private final String message;
        private final DateTimeRange range;

        private BookingValidation(boolean success, String message, DateTimeRange range) {
            this.success = success;
            this.message = message;
            this.range = range;
        }

        private static BookingValidation success(DateTimeRange range) {
            return new BookingValidation(true, null, range);
        }

        private static BookingValidation fail(String message) {
            return new BookingValidation(false, message, null);
        }
    }

    private static class BookingRecord {
        private final int id;
        private final String cmsId;
        private final int slotId;
        private final String matchType;
        private final LocalDateTime startAt;
        private final LocalDateTime endAt;
        private final boolean penaltyApplied;

        private BookingRecord(int id, String cmsId, int slotId, String matchType, LocalDateTime startAt, LocalDateTime endAt, boolean penaltyApplied) {
            this.id = id;
            this.cmsId = cmsId;
            this.slotId = slotId;
            this.matchType = matchType;
            this.startAt = startAt;
            this.endAt = endAt;
            this.penaltyApplied = penaltyApplied;
        }
    }

    private static class SlotCandidate {
        private final int slotId;
        private final String slotDate;
        private final String time;
        private final String startAtText;
        private final String endAtText;
        private final LocalDateTime startAt;

        private SlotCandidate(int slotId, String slotDate, String time, String startAtText, String endAtText, LocalDateTime startAt) {
            this.slotId = slotId;
            this.slotDate = slotDate;
            this.time = time;
            this.startAtText = startAtText;
            this.endAtText = endAtText;
            this.startAt = startAt;
        }
    }
}



