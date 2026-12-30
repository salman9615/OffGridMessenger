package com.example.offgridmessenger.db;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {UserEntity.class, MessageEntity.class}, version = 8, exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {
    private static volatile AppDatabase INSTANCE;

    public abstract UserDao userDao();
    public abstract MessageDao messageDao();

    /**
     * Adds unique IDs. Existing chats were saved under a peer's name only, so each one is kept under
     * a "legacy:<name>" ID. They stay readable, but are never linked to a real peer just because
     * someone later uses the same name, and their unsent messages are not delivered to anyone.
     */
    public static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE users ADD COLUMN userId TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN peerId TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN msgId TEXT");
            db.execSQL("UPDATE messages SET peerId = 'legacy:' || LOWER(TRIM(peerName)) WHERE peerId IS NULL");
            db.execSQL("UPDATE messages SET isPendingSync = 0 WHERE peerId LIKE 'legacy:%'");
        }
    };

    /** Adds message delivery status (queued / sent / delivered / read) and read-receipt tracking. */
    public static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE messages ADD COLUMN status INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE messages ADD COLUMN readReceiptSent INTEGER NOT NULL DEFAULT 0");
            // Old sent messages that already left the phone count as sent; still-queued ones stay queued.
            db.execSQL("UPDATE messages SET status = 1 WHERE isSent = 1 AND isPendingSync = 0");
            // Never send read receipts for messages that were received before this feature existed.
            db.execSQL("UPDATE messages SET readReceiptSent = 1 WHERE isSent = 0");
        }
    };

    /** Adds database indexes for high performance chat querying. */
    public static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_accountUser_peerId_msgId` ON `messages` (`accountUser`, `peerId`, `msgId`)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_accountUser_peerId_timestamp` ON `messages` (`accountUser`, `peerId`, `timestamp`)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_accountUser_peerId_status` ON `messages` (`accountUser`, `peerId`, `status`)");
        }
    };

    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            "offgrid_messenger.db"
                    )
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .allowMainThreadQueries()
                    .build();
                }
            }
        }
        return INSTANCE;
    }
}
