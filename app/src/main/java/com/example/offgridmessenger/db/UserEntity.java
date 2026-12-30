package com.example.offgridmessenger.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "users")
public class UserEntity {
    @PrimaryKey
    @NonNull
    public String username;

    public String fullName;
    public String passwordHash;
    /** Holds a hash, never the code itself. The column name is unchanged to avoid wiping the DB. */
    public String recoveryCode;
    /** Permanent unique ID other devices know this user by. The username is only a label. */
    public String userId;

    public UserEntity(@NonNull String username, String fullName, String passwordHash, String recoveryCode) {
        this.username = username;
        this.fullName = fullName;
        this.passwordHash = passwordHash;
        this.recoveryCode = recoveryCode;
    }
}
