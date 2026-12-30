package com.example.offgridmessenger.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface UserDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertUser(UserEntity user);

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    UserEntity getUser(String username);

    @Query("UPDATE users SET passwordHash = :newPass WHERE username = :username")
    void updatePassword(String username, String newPass);

    @Query("SELECT userId FROM users WHERE username = :username LIMIT 1")
    String getUserId(String username);

    /** Only fills a missing ID, so an existing one can never be replaced. Returns rows changed. */
    @Query("UPDATE users SET userId = :userId WHERE username = :username AND userId IS NULL")
    int setUserIdIfMissing(String username, String userId);

    @Query("SELECT * FROM users")
    List<UserEntity> getAllUsers();

    @Query("UPDATE users SET recoveryCode = :recoveryHash WHERE username = :username")
    void updateRecoveryCode(String username, String recoveryHash);

    @Query("UPDATE users SET passwordHash = :passwordHash, recoveryCode = :recoveryHash WHERE username = :username")
    void resetCredentials(String username, String passwordHash, String recoveryHash);
}
