package com.tt.database;

import com.tt.models.Slot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseManagerCoreTest {

    private Path dbPath;

    @BeforeEach
    void setup() throws Exception {
        dbPath = Files.createTempFile("tt-test-", ".db");
        System.setProperty("tt.db.url", "jdbc:sqlite:" + dbPath.toAbsolutePath());
        DatabaseManager.initializeDatabase();
    }

    @AfterEach
    void cleanup() throws Exception {
        System.clearProperty("tt.db.url");
        Files.deleteIfExists(dbPath);
    }

    @Test
    void bookingTransactionCommitsBookingAndCreditTogether() throws Exception {
        seedPlayer("1001", "Ali", 1, "PLAYER");
        int slotId = seedFutureSlot(1);

        DatabaseManager.BookingResult result = DatabaseManager.bookSlotWithCredit("1001", slotId, "Singles");
        assertTrue(result.success, result.message);

        assertEquals(1, countRows("SELECT COUNT(*) FROM bookings WHERE cms_id='1001' AND slot_id=" + slotId + " AND status='booked'"));
        assertEquals(0, scalarInt("SELECT weekly_credits FROM players WHERE cms_id='1001'"));
    }

    @Test
    void availableSlotsAreOrderedChronologicallyInsteadOfLexicographically() {
        LocalDate date = LocalDate.now().plusDays(1);

        List<Slot> slots = DatabaseManager.getAvailableSlots(date);
        assertEquals(16, slots.size());
        assertEquals("9:00-10:00", slots.get(0).getTime());
        assertEquals("10:00-11:00", slots.get(1).getTime());
        assertEquals("11:00-12:00", slots.get(2).getTime());
    }

    @Test
    void bookingTransactionRollsBackWhenNoCredits() throws Exception {
        seedPlayer("1002", "Sara", 0, "PLAYER");
        int slotId = seedFutureSlot(1);

        DatabaseManager.BookingResult result = DatabaseManager.bookSlotWithCredit("1002", slotId, "Singles");
        assertFalse(result.success);

        assertEquals(0, countRows("SELECT COUNT(*) FROM bookings WHERE cms_id='1002'"));
        assertEquals(0, scalarInt("SELECT weekly_credits FROM players WHERE cms_id='1002'"));
    }

    @Test
    void weeklyResetAppliesPenaltyToCreditsThenClearsPenaltyCount() throws Exception {
        seedPlayer("7001", "PenaltyTwo", 0, "PLAYER");
        seedPlayer("7002", "PenaltyFive", 0, "PLAYER");
        seedPlayer("7003", "NoPenalty", 0, "PLAYER");

        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("UPDATE players SET weekly_credits = 0, penalty_count = 2, last_credit_reset_week = '2000-01-03' WHERE cms_id='7001'");
            stmt.execute("UPDATE players SET weekly_credits = 0, penalty_count = 5, last_credit_reset_week = '2000-01-03' WHERE cms_id='7002'");
            stmt.execute("UPDATE players SET weekly_credits = 0, penalty_count = 0, last_credit_reset_week = '2000-01-03' WHERE cms_id='7003'");
        }

        DatabaseManager.resetWeeklyCreditsIfNeeded();

        assertEquals(1, scalarInt("SELECT weekly_credits FROM players WHERE cms_id='7001'"));
        assertEquals(0, scalarInt("SELECT penalty_count FROM players WHERE cms_id='7001'"));

        assertEquals(0, scalarInt("SELECT weekly_credits FROM players WHERE cms_id='7002'"));
        assertEquals(0, scalarInt("SELECT penalty_count FROM players WHERE cms_id='7002'"));

        assertEquals(3, scalarInt("SELECT weekly_credits FROM players WHERE cms_id='7003'"));
        assertEquals(0, scalarInt("SELECT penalty_count FROM players WHERE cms_id='7003'"));

        // Same-week call should not re-apply reset for the same player.
        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("UPDATE players SET penalty_count = 2 WHERE cms_id='7001'");
        }

        DatabaseManager.resetWeeklyCreditsIfNeeded();

        assertEquals(1, scalarInt("SELECT weekly_credits FROM players WHERE cms_id='7001'"));
        assertEquals(2, scalarInt("SELECT penalty_count FROM players WHERE cms_id='7001'"));
    }

    @Test
    void singlesResultSavesAndMarksBookingsCompleted() throws Exception {
        seedPlayer("2001", "P1", 3, "PLAYER");
        seedPlayer("2002", "P2", 3, "PLAYER");
        int slotId = seedFutureSlot(1);

        seedBooking("2001", slotId, "Singles");
        seedBooking("2002", slotId, "Singles");

        DatabaseManager.OperationResult result = DatabaseManager.saveResultInternal(slotId, "Singles", "2001", null);
        assertTrue(result.success, result.message);

        assertEquals(1, countRows("SELECT COUNT(*) FROM matches WHERE slot_id=" + slotId + " AND match_type='Singles'"));
        assertEquals(2, countRows("SELECT COUNT(*) FROM match_players mp JOIN matches m ON mp.match_id=m.id WHERE m.slot_id=" + slotId));
        assertEquals(0, countRows("SELECT COUNT(*) FROM bookings WHERE slot_id=" + slotId + " AND status='booked'"));
        assertEquals(2, countRows("SELECT COUNT(*) FROM bookings WHERE slot_id=" + slotId + " AND status='completed'"));
    }

    @Test
    void resultEntryIsAllowedDuringTheSlotAndGraceWindow() throws Exception {
        seedPlayer("2501", "Runner1", 3, "PLAYER");
        seedPlayer("2502", "Runner2", 3, "PLAYER");
        int slotId = seedFutureSlot(1);

        seedBookingWithWindow("2501", slotId, "Singles", -10, 50);
        seedBookingWithWindow("2502", slotId, "Singles", -10, 50);

        List<Slot> eligibleSlots = DatabaseManager.getEligibleSlotsForResultEntry("2501");
        assertEquals(1, eligibleSlots.size());
        assertEquals(slotId, eligibleSlots.get(0).getId());

        DatabaseManager.OperationResult result = DatabaseManager.saveResultInternal(slotId, "Singles", "2501", null);
        assertTrue(result.success, result.message);
    }

    @Test
    void resultEntryIsRejectedAfterGraceWindowExpires() throws Exception {
        seedPlayer("2601", "Late1", 3, "PLAYER");
        seedPlayer("2602", "Late2", 3, "PLAYER");
        int slotId = seedFutureSlot(1);

        seedBookingWithWindow("2601", slotId, "Singles", -90, -31);
        seedBookingWithWindow("2602", slotId, "Singles", -90, -31);

        DatabaseManager.OperationResult result = DatabaseManager.saveResultInternal(slotId, "Singles", "2601", null);
        assertFalse(result.success);
        assertEquals(0, countRows("SELECT COUNT(*) FROM matches WHERE slot_id=" + slotId));
    }

    @Test
    void leaderboardSortingUsesScoreThenWinRateThenMatchesThenElo() throws Exception {
        seedPlayer("3001", "A", 3, "PLAYER");
        seedPlayer("3002", "B", 3, "PLAYER");
        seedPlayer("3003", "C", 3, "PLAYER");

        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("UPDATE players SET elo_rating = 1100 WHERE cms_id='3001'");
            stmt.execute("UPDATE players SET elo_rating = 1000 WHERE cms_id='3002'");
            stmt.execute("UPDATE players SET elo_rating = 1200 WHERE cms_id='3003'");

            // A: 2 wins, 0 losses => score 6
            insertMatchAndPlayerRows(conn, 11, "Singles", "3001", "WINNER");
            insertMatchAndPlayerRows(conn, 12, "Singles", "3001", "WINNER");

            // B: 1 win, 0 losses => score 3
            insertMatchAndPlayerRows(conn, 13, "Singles", "3002", "WINNER");

            // C: 1 win, 0 losses but 1 no_show => score 1
            insertMatchAndPlayerRows(conn, 14, "Singles", "3003", "WINNER");
            stmt.execute("INSERT INTO bookings (cms_id, slot_id, match_type, status, booked_for_start_at, booked_for_end_at, penalty_applied) VALUES ('3003', 99, 'Singles', 'no_show', datetime('now','-2 hours'), datetime('now','-1 hour'), 1)");
        }

        var leaderboard = DatabaseManager.getLeaderboard();
        assertEquals(3, leaderboard.size());
        assertEquals("3001", leaderboard.get(0).cmsId);
        assertEquals("3002", leaderboard.get(1).cmsId);
        assertEquals("3003", leaderboard.get(2).cmsId);
        assertEquals(2, leaderboard.get(0).matchesPlayed);
        assertEquals(1, leaderboard.get(1).matchesPlayed);
    }

    @Test
    void expiredBookingsApplyPenaltyOnce() throws Exception {
        seedPlayer("4001", "NoShow1", 3, "PLAYER");
        seedPlayer("4002", "NoShow2", 3, "PLAYER");
        int slotId = seedPastSlot(1);

        seedPastBooking("4001", slotId, "Singles");
        seedPastBooking("4002", slotId, "Singles");

        DatabaseManager.processExpiredBookings();
        DatabaseManager.processExpiredBookings();

        assertEquals(2, countRows("SELECT COUNT(*) FROM bookings WHERE slot_id=" + slotId + " AND status='no_show'"));
        assertEquals(1, scalarInt("SELECT penalty_count FROM players WHERE cms_id='4001'"));
        assertEquals(1, scalarInt("SELECT penalty_count FROM players WHERE cms_id='4002'"));
        assertEquals(2, countRows("SELECT COUNT(*) FROM penalty_logs"));
    }

    @Test
    void initializeDatabaseMigratesLegacySlotsColumns() throws Exception {
        Path legacyDb = Files.createTempFile("tt-legacy-", ".db");
        System.setProperty("tt.db.url", "jdbc:sqlite:" + legacyDb.toAbsolutePath());

        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE players (cms_id TEXT PRIMARY KEY, name TEXT, email TEXT, password TEXT)");
            stmt.execute("CREATE TABLE slots (id INTEGER PRIMARY KEY AUTOINCREMENT, table_number INTEGER, slot_day TEXT, time TEXT, is_available INTEGER)");
            stmt.execute("INSERT INTO slots (table_number, slot_day, time, is_available) VALUES (1, 'Monday', '9:00-10:00', 1)");
            stmt.execute("CREATE TABLE bookings (id INTEGER PRIMARY KEY AUTOINCREMENT, cms_id TEXT, slot_id INTEGER, match_type TEXT, status TEXT)");
            stmt.execute("CREATE TABLE matches (id INTEGER PRIMARY KEY AUTOINCREMENT, slot_id INTEGER, match_type TEXT, winner_cms TEXT, played_at TEXT)");
            stmt.execute("CREATE TABLE match_players (match_id INTEGER, cms_id TEXT, score INTEGER, result TEXT)");
            stmt.execute("CREATE TABLE penalty_logs (id INTEGER PRIMARY KEY AUTOINCREMENT, cms_id TEXT, date TEXT, reason TEXT)");
            stmt.execute("CREATE TABLE ping_pong_tables (table_id INTEGER PRIMARY KEY, location TEXT, condition TEXT)");
        }

        DatabaseManager.initializeDatabase();

        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(slots)")) {
            boolean hasTableId = false;
            boolean hasSlotDate = false;
            while (rs.next()) {
                String name = rs.getString("name");
                if ("table_id".equalsIgnoreCase(name)) {
                    hasTableId = true;
                }
                if ("slot_date".equalsIgnoreCase(name)) {
                    hasSlotDate = true;
                }
            }
            assertTrue(hasTableId);
            assertTrue(hasSlotDate);
        }

        Files.deleteIfExists(legacyDb);
    }

    @Test
    void liveAvailabilityShowsEloAndExcludesRequester() throws Exception {
        seedPlayer("5001", "Requester", 3, "PLAYER");
        seedPlayer("5002", "LiveA", 3, "PLAYER");
        seedPlayer("5003", "LiveB", 3, "PLAYER");

        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("UPDATE players SET elo_rating = 1300 WHERE cms_id='5002'");
            stmt.execute("UPDATE players SET elo_rating = 1100 WHERE cms_id='5003'");
        }

        assertTrue(DatabaseManager.setAvailableToPlayNow("5002", true));
        assertTrue(DatabaseManager.setAvailableToPlayNow("5003", true));

        List<DatabaseManager.LiveAvailablePlayer> list = DatabaseManager.getLiveAvailablePlayers("5001");
        assertEquals(2, list.size());
        assertEquals("5002", list.get(0).cmsId);
        assertEquals(1300, list.get(0).eloRating);
        assertEquals("5003", list.get(1).cmsId);
    }

    @Test
    void quickMatchSinglesBooksNearestFreeSlotForBothPlayers() throws Exception {
        seedPlayer("6001", "Me", 3, "PLAYER");
        seedPlayer("6002", "Opponent", 3, "PLAYER");

        int slotId = seedFutureSlot(1);
        assertTrue(DatabaseManager.setAvailableToPlayNow("6001", true));
        assertTrue(DatabaseManager.setAvailableToPlayNow("6002", true));

        DatabaseManager.OperationResult result = DatabaseManager.quickMatchSinglesNow("6001", "6002");
        assertTrue(result.success, result.message);

        assertEquals(2, countRows("SELECT COUNT(*) FROM bookings WHERE slot_id=" + slotId + " AND match_type='Singles' AND status='booked'"));
        assertEquals(2, scalarInt("SELECT weekly_credits FROM players WHERE cms_id='6001'"));
        assertEquals(2, scalarInt("SELECT weekly_credits FROM players WHERE cms_id='6002'"));
        assertFalse(DatabaseManager.isAvailableToPlayNow("6001"));
        assertFalse(DatabaseManager.isAvailableToPlayNow("6002"));
    }

    private void seedPlayer(String cmsId, String name, int credits, String role) throws Exception {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "INSERT INTO players (cms_id, name, email, password, weekly_credits, penalty_count, user_role, elo_rating) VALUES (?, ?, ?, ?, ?, 0, ?, 1000)")) {
            stmt.setString(1, cmsId);
            stmt.setString(2, name);
            stmt.setString(3, cmsId + "@test.com");
            stmt.setString(4, "pass");
            stmt.setInt(5, credits);
            stmt.setString(6, role);
            stmt.executeUpdate();
        }
    }

    private int seedFutureSlot(int tableId) throws Exception {
        LocalDate d = LocalDate.now().plusDays(1);
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "INSERT INTO slots (table_id, day, slot_date, time, is_available) VALUES (?, 'Monday', ?, '9:00-10:00', 1)",
                     Statement.RETURN_GENERATED_KEYS)) {
            stmt.setInt(1, tableId);
            stmt.setString(2, d.toString());
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                assertTrue(rs.next());
                return rs.getInt(1);
            }
        }
    }

    private int seedPastSlot(int tableId) throws Exception {
        LocalDate d = LocalDate.now().minusDays(1);
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "INSERT INTO slots (table_id, day, slot_date, time, is_available) VALUES (?, 'Monday', ?, '9:00-10:00', 1)",
                     Statement.RETURN_GENERATED_KEYS)) {
            stmt.setInt(1, tableId);
            stmt.setString(2, d.toString());
            stmt.executeUpdate();
            try (ResultSet rs = stmt.getGeneratedKeys()) {
                assertTrue(rs.next());
                return rs.getInt(1);
            }
        }
    }

    private void seedBooking(String cmsId, int slotId, String matchType) throws Exception {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "INSERT INTO bookings (cms_id, slot_id, match_type, status, booked_for_start_at, booked_for_end_at, penalty_applied) VALUES (?, ?, ?, 'booked', datetime('now', '-10 minutes'), datetime('now', '+50 minutes'), 0)")) {
            stmt.setString(1, cmsId);
            stmt.setInt(2, slotId);
            stmt.setString(3, matchType);
            stmt.executeUpdate();
        }
    }

    private void seedBookingWithWindow(String cmsId, int slotId, String matchType, long startOffsetMinutes, long endOffsetMinutes) throws Exception {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        String startAt = LocalDateTime.now().plusMinutes(startOffsetMinutes).format(formatter);
        String endAt = LocalDateTime.now().plusMinutes(endOffsetMinutes).format(formatter);

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "INSERT INTO bookings (cms_id, slot_id, match_type, status, booked_for_start_at, booked_for_end_at, penalty_applied) VALUES (?, ?, ?, 'booked', ?, ?, 0)")) {
            stmt.setString(1, cmsId);
            stmt.setInt(2, slotId);
            stmt.setString(3, matchType);
            stmt.setString(4, startAt);
            stmt.setString(5, endAt);
            stmt.executeUpdate();
        }
    }

    private void seedPastBooking(String cmsId, int slotId, String matchType) throws Exception {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "INSERT INTO bookings (cms_id, slot_id, match_type, status, booked_for_start_at, booked_for_end_at, penalty_applied) VALUES (?, ?, ?, 'booked', datetime('now', '-4 hours'), datetime('now', '-3 hours'), 0)")) {
            stmt.setString(1, cmsId);
            stmt.setInt(2, slotId);
            stmt.setString(3, matchType);
            stmt.executeUpdate();
        }
    }

    private void insertMatchAndPlayerRows(Connection conn, int slotId, String matchType, String cmsId, String result) throws Exception {
        try (PreparedStatement m = conn.prepareStatement(
                "INSERT INTO matches (slot_id, match_type, winner_cms, played_at) VALUES (?, ?, ?, datetime('now'))",
                Statement.RETURN_GENERATED_KEYS)) {
            m.setInt(1, slotId);
            m.setString(2, matchType);
            m.setString(3, cmsId);
            m.executeUpdate();
            try (ResultSet rs = m.getGeneratedKeys()) {
                assertTrue(rs.next());
                int matchId = rs.getInt(1);
                try (PreparedStatement mp = conn.prepareStatement("INSERT INTO match_players (match_id, cms_id, score, result) VALUES (?, ?, 0, ?)") ) {
                    mp.setInt(1, matchId);
                    mp.setString(2, cmsId);
                    mp.setString(3, result);
                    mp.executeUpdate();
                }
            }
        }
    }

    private int countRows(String sql) throws Exception {
        return scalarInt(sql);
    }

    private int scalarInt(String sql) throws Exception {
        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            assertNotNull(rs);
            assertTrue(rs.next());
            return rs.getInt(1);
        }
    }
}

