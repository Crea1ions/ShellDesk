package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profiles ORDER BY id ASC")
    fun observeProfiles(): Flow<List<UserProfileEntity>>

    @Query("SELECT * FROM user_profiles WHERE isActive = 1 LIMIT 1")
    fun observeActiveProfile(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profiles WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveProfileOnce(): UserProfileEntity?

    @Query("SELECT * FROM user_profiles")
    suspend fun getAllOnce(): List<UserProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: UserProfileEntity): Long

    @Update
    suspend fun updateProfile(profile: UserProfileEntity)

    @Query("UPDATE user_profiles SET isActive = CASE WHEN id = :profileId THEN 1 ELSE 0 END")
    suspend fun setActiveProfile(profileId: Int)

    @Query("DELETE FROM user_profiles WHERE id = :profileId")
    suspend fun deleteProfile(profileId: Int)
}

@Dao
interface AptPackageDao {
    @Query("SELECT * FROM apt_packages WHERE installed = 1 ORDER BY packageName ASC")
    fun observeInstalledPackages(): Flow<List<AptPackageEntity>>

    @Query("SELECT * FROM apt_packages WHERE installed = 1 AND installedVersion IS NOT NULL AND installedVersion != version ORDER BY packageName ASC")
    fun observeUpgradablePackages(): Flow<List<AptPackageEntity>>

    @Query("SELECT COUNT(*) FROM apt_packages")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM apt_packages WHERE installed = 1")
    fun observeInstalledCount(): Flow<Int>

    @Query(
        """
        SELECT * FROM apt_packages
        WHERE (:onlyInstalled = 0 OR installed = 1)
          AND (:onlyCompatible = 0 OR architecture = 'all' OR packageName IN (:compatiblePackages))
          AND (:section = 'Toutes' OR section = :section)
          AND (
            :query = '' OR
            packageName LIKE '%' || :query || '%' OR
            description LIKE '%' || :query || '%'
          )
        ORDER BY
          installed DESC,
          CASE WHEN packageName IN (:compatiblePackages) THEN 0 ELSE 1 END,
          CASE
            WHEN :query != '' AND packageName = :query THEN 0
            WHEN :query != '' AND packageName LIKE :query || '%' THEN 1
            ELSE 2
          END,
          packageName ASC
        LIMIT :limit
        """
    )
    fun observeCatalogFiltered(
        query: String,
        section: String,
        onlyInstalled: Boolean,
        onlyCompatible: Boolean,
        compatiblePackages: List<String>,
        limit: Int = 120
    ): Flow<List<AptPackageEntity>>

    @Query("SELECT DISTINCT section FROM apt_packages WHERE section != '' ORDER BY section ASC LIMIT 30")
    fun observeTopSections(): Flow<List<String>>

    @Query("SELECT * FROM apt_packages WHERE installed = 1 ORDER BY packageName ASC")
    suspend fun getInstalledOnce(): List<AptPackageEntity>

    @Query("SELECT * FROM apt_packages WHERE installed = 1 AND installedVersion IS NOT NULL AND installedVersion != version ORDER BY packageName ASC")
    suspend fun getUpgradableOnce(): List<AptPackageEntity>

    @Query(
        """
        SELECT * FROM apt_packages
        WHERE packageName LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%'
        ORDER BY
          CASE
            WHEN packageName = :query THEN 0
            WHEN packageName LIKE :query || '%' THEN 1
            ELSE 2
          END,
          packageName ASC
        LIMIT :limit
        """
    )
    suspend fun searchOnce(query: String, limit: Int = 50): List<AptPackageEntity>

    @Query("SELECT * FROM apt_packages ORDER BY installed DESC, packageName ASC LIMIT :limit")
    suspend fun listOnce(limit: Int = 100): List<AptPackageEntity>

    @Query("SELECT COUNT(*) FROM apt_packages")
    suspend fun countAllOnce(): Int

    @Query("SELECT * FROM apt_packages WHERE packageName = :name LIMIT 1")
    suspend fun getPackage(name: String): AptPackageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(packages: List<AptPackageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOne(pkg: AptPackageEntity)

    @Query("DELETE FROM apt_packages WHERE installed = 0 AND repoComponent != 'local-deb'")
    suspend fun clearNonInstalledCatalog()

    @Query(
        """
        UPDATE apt_packages
        SET installed = :installed,
            installedVersion = :installedVersion,
            installedFilesCount = :filesCount,
            updatedAtMs = :timestamp
        WHERE packageName = :name
        """
    )
    suspend fun updateInstallState(
        name: String,
        installed: Boolean,
        installedVersion: String?,
        filesCount: Int,
        timestamp: Long = System.currentTimeMillis()
    )
}

@Dao
interface LinuxServiceDao {
    @Query("SELECT * FROM linux_services ORDER BY serviceName ASC")
    fun observeServices(): Flow<List<LinuxServiceEntity>>

    @Query("SELECT * FROM linux_services")
    suspend fun getAllOnce(): List<LinuxServiceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(services: List<LinuxServiceEntity>)

    @Query("UPDATE linux_services SET active = :active WHERE serviceName = :serviceName")
    suspend fun setServiceActive(serviceName: String, active: Boolean)

    @Query("UPDATE linux_services SET enabledOnBoot = :enabled WHERE serviceName = :serviceName")
    suspend fun setServiceEnabled(serviceName: String, enabled: Boolean)
}

@Dao
interface TerminalHistoryDao {
    @Query("SELECT * FROM terminal_history WHERE username = :username ORDER BY id DESC LIMIT 100")
    fun observeHistory(username: String): Flow<List<TerminalHistoryEntity>>

    @Query("SELECT command FROM terminal_history WHERE username = :username ORDER BY id DESC LIMIT 100")
    suspend fun getRecentCommands(username: String): List<String>

    @Insert
    suspend fun insertCommand(entry: TerminalHistoryEntity)

    @Query("DELETE FROM terminal_history WHERE username = :username")
    suspend fun clearHistory(username: String)
}

@Dao
interface StackConfigDao {
    @Query("SELECT * FROM stack_config WHERE id = 1 LIMIT 1")
    fun observeConfig(): Flow<StackConfigEntity?>

    @Query("SELECT * FROM stack_config WHERE id = 1 LIMIT 1")
    suspend fun getConfigOnce(): StackConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveConfig(config: StackConfigEntity)
}

@Dao
interface LocalLlmModelDao {
    @Query("SELECT * FROM local_llm_models ORDER BY isDownloaded DESC, isPreset DESC, createdAtMs ASC")
    fun observeModels(): Flow<List<LocalLlmModelEntity>>

    @Query("SELECT * FROM local_llm_models")
    suspend fun getAllOnce(): List<LocalLlmModelEntity>

    @Query("SELECT * FROM local_llm_models WHERE id = :id LIMIT 1")
    suspend fun getByIdOnce(id: String): LocalLlmModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(model: LocalLlmModelEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(models: List<LocalLlmModelEntity>)

    @Query("DELETE FROM local_llm_models WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface RemoteHostDao {
    @Query("SELECT * FROM remote_hosts ORDER BY lastConnectedAtMs DESC, id ASC")
    fun observeHosts(): Flow<List<RemoteHostEntity>>

    @Query("SELECT * FROM remote_hosts WHERE id = :id LIMIT 1")
    suspend fun getByIdOnce(id: Int): RemoteHostEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(host: RemoteHostEntity): Long

    @Query("DELETE FROM remote_hosts WHERE id = :id")
    suspend fun deleteById(id: Int)
}

