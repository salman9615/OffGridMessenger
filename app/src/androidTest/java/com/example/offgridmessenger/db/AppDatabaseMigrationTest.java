package com.example.offgridmessenger.db;

import android.database.Cursor;
import androidx.room.testing.MigrationTestHelper;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class AppDatabaseMigrationTest {
    private static final String TEST_DB = "migration-test";

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase.class.getCanonicalName(),
            new FrameworkSQLiteOpenHelperFactory()
    );

    @Test
    public void migrate5To6() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 5);

        // Insert sample data in schema 5
        db.execSQL("INSERT INTO users (username, fullName, passwordHash, recoveryCode) VALUES ('user1', 'User One', 'hash', 'code')");
        db.execSQL("INSERT INTO messages (id, accountUser, peerName, messageText, isSent, timestamp, isPendingSync, isRead) VALUES (1, 'user1', ' Alice ', 'Hello', 1, 1000, 1, 0)");
        db.close();

        // Migrate to version 6
        db = helper.runMigrationsAndValidate(TEST_DB, 6, true, AppDatabase.MIGRATION_5_6);

        // Verify users table has userId column
        Cursor userCursor = db.query("SELECT userId FROM users WHERE username = 'user1'");
        assertNotNull(userCursor);
        assertTrue(userCursor.moveToFirst());
        userCursor.close();

        // Verify messages table has peerId column migrated to 'legacy:alice'
        Cursor msgCursor = db.query("SELECT peerId, isPendingSync FROM messages WHERE id = 1");
        assertNotNull(msgCursor);
        assertTrue(msgCursor.moveToFirst());
        assertEquals("legacy:alice", msgCursor.getString(0));
        assertEquals(0, msgCursor.getInt(1)); // isPendingSync should be updated to 0 for legacy chats
        msgCursor.close();
    }

    @Test
    public void migrate6To7() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 6);

        // Insert sample data in schema 6
        db.execSQL("INSERT INTO messages (id, accountUser, peerName, messageText, isSent, timestamp, isPendingSync, isRead, peerId, msgId) VALUES (1, 'user1', 'Alice', 'Hello', 1, 1000, 0, 1, 'uuid-1', 'msg-1')");
        db.execSQL("INSERT INTO messages (id, accountUser, peerName, messageText, isSent, timestamp, isPendingSync, isRead, peerId, msgId) VALUES (2, 'user1', 'Alice', 'Incoming', 0, 2000, 0, 1, 'uuid-1', 'msg-2')");
        db.close();

        // Migrate to version 7
        db = helper.runMigrationsAndValidate(TEST_DB, 7, true, AppDatabase.MIGRATION_6_7);

        // Verify message 1 status is 1 (SENT)
        Cursor msg1 = db.query("SELECT status FROM messages WHERE id = 1");
        assertTrue(msg1.moveToFirst());
        assertEquals(1, msg1.getInt(0));
        msg1.close();

        // Verify message 2 readReceiptSent is 1
        Cursor msg2 = db.query("SELECT readReceiptSent FROM messages WHERE id = 2");
        assertTrue(msg2.moveToFirst());
        assertEquals(1, msg2.getInt(0));
        msg2.close();
    }

    @Test
    public void migrate7To8() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 7);
        db.close();

        db = helper.runMigrationsAndValidate(TEST_DB, 8, true, AppDatabase.MIGRATION_7_8);
        assertNotNull(db);
    }

    @Test
    public void migrateAll5To8() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 5);
        db.close();

        helper.runMigrationsAndValidate(TEST_DB, 8, true, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8);
    }
}
