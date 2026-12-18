package com.simplehrm.local.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface CompanyProfileDao {
    @Query("SELECT * FROM company_profile WHERE id = 1 LIMIT 1")
    fun observeProfile(): Flow<CompanyProfileEntity?>

    @Query("SELECT * FROM company_profile WHERE id = 1 LIMIT 1")
    suspend fun getProfile(): CompanyProfileEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(profile: CompanyProfileEntity): Long

    @Upsert
    suspend fun upsert(profile: CompanyProfileEntity)
}

@Dao
interface StaffDao {
    @Query("SELECT * FROM staff WHERE isArchived = 0 ORDER BY fullName COLLATE NOCASE ASC")
    fun observeActiveStaff(): Flow<List<StaffEntity>>

    @Query("SELECT * FROM staff ORDER BY isArchived ASC, fullName COLLATE NOCASE ASC")
    fun observeAllStaff(): Flow<List<StaffEntity>>

    @Query("SELECT * FROM staff WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<StaffEntity?>

    @Query("SELECT * FROM staff WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): StaffEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(staff: StaffEntity): Long

    @Update
    suspend fun update(staff: StaffEntity)

    @Query("UPDATE staff SET isArchived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean)

    @Query("DELETE FROM staff WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicles WHERE isArchived = 0 ORDER BY vehicleName COLLATE NOCASE ASC")
    fun observeActiveVehicles(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles ORDER BY isArchived ASC, vehicleName COLLATE NOCASE ASC")
    fun observeAllVehicles(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<VehicleEntity?>

    @Query("SELECT * FROM vehicles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): VehicleEntity?

    @Query("SELECT COUNT(*) FROM vehicles WHERE plateNumber = :plateNumber COLLATE NOCASE AND id != :excludeId")
    suspend fun countDuplicatePlate(plateNumber: String, excludeId: Long = 0L): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(vehicle: VehicleEntity): Long

    @Update
    suspend fun update(vehicle: VehicleEntity)

    @Query("UPDATE vehicles SET isArchived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean)

    @Query("DELETE FROM vehicles WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface DocumentDao {
    @Query(
        """
        SELECT * FROM documents
        ORDER BY expiryDate IS NULL ASC, expiryDate ASC, title COLLATE NOCASE ASC
        """
    )
    fun observeAllDocuments(): Flow<List<DocumentEntity>>

    @Query(
        """
        SELECT * FROM documents
        WHERE ownerType = :ownerType AND ownerId = :ownerId
        ORDER BY expiryDate IS NULL ASC, expiryDate ASC, title COLLATE NOCASE ASC
        """
    )
    fun observeForOwner(ownerType: DocumentOwnerType, ownerId: Long): Flow<List<DocumentEntity>>

    @Query(
        """
        SELECT * FROM documents
        WHERE expiryDate IS NOT NULL AND expiryDate <= :cutoffDate
        ORDER BY expiryDate ASC, title COLLATE NOCASE ASC
        """
    )
    fun observeExpiringUpTo(cutoffDate: LocalDate): Flow<List<DocumentEntity>>

    @Query(
        """
        SELECT * FROM documents
        WHERE expiryDate IS NOT NULL AND expiryDate <= :cutoffDate
        ORDER BY expiryDate ASC
        """
    )
    suspend fun getDocumentsDueForCheck(cutoffDate: LocalDate): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(document: DocumentEntity): Long

    @Update
    suspend fun update(document: DocumentEntity)

    @Query(
        """
        UPDATE documents
        SET lastNotifiedStage = :stage,
            lastNotifiedExpiryDate = :expiryDate,
            updatedAtMillis = :updatedAtMillis
        WHERE id = :id
        """
    )
    suspend fun markNotified(
        id: Long,
        stage: NotificationStage,
        expiryDate: LocalDate,
        updatedAtMillis: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM documents WHERE ownerType = :ownerType AND ownerId = :ownerId")
    suspend fun deleteForOwner(ownerType: DocumentOwnerType, ownerId: Long)
}

@Dao
interface VacationDao {
    @Query("SELECT * FROM vacation_periods WHERE staffId = :staffId ORDER BY startDate DESC")
    fun observeForStaff(staffId: Long): Flow<List<VacationPeriodEntity>>

    @Query(
        """
        SELECT * FROM vacation_periods
        WHERE staffId = :staffId
          AND startDate <= :rangeEnd
          AND (rejoinDate IS NULL OR rejoinDate > :rangeStart)
        ORDER BY startDate ASC
        """
    )
    suspend fun getOverlappingRange(
        staffId: Long,
        rangeStart: LocalDate,
        rangeEnd: LocalDate
    ): List<VacationPeriodEntity>

    @Query(
        """
        SELECT * FROM vacation_periods
        WHERE staffId = :staffId
          AND startDate <= :rangeEnd
          AND (rejoinDate IS NULL OR rejoinDate > :rangeStart)
        ORDER BY startDate ASC
        """
    )
    fun observeOverlappingRange(
        staffId: Long,
        rangeStart: LocalDate,
        rangeEnd: LocalDate
    ): Flow<List<VacationPeriodEntity>>

    @Query(
        """
        SELECT * FROM vacation_periods
        WHERE startDate <= :today
          AND (rejoinDate IS NULL OR rejoinDate > :today)
        ORDER BY startDate ASC
        """
    )
    fun observeCurrentlyOnVacation(today: LocalDate): Flow<List<VacationPeriodEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(period: VacationPeriodEntity): Long

    @Update
    suspend fun update(period: VacationPeriodEntity)

    @Query("DELETE FROM vacation_periods WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface AdvanceDao {
    @Query(
        """
        SELECT * FROM advance_entries
        WHERE staffId = :staffId AND date >= :startDate AND date <= :endDate
        ORDER BY date DESC, id DESC
        """
    )
    fun observeForStaffInRange(
        staffId: Long,
        startDate: LocalDate,
        endDate: LocalDate
    ): Flow<List<AdvanceEntryEntity>>

    @Query(
        """
        SELECT COALESCE(SUM(amountMinor), 0) FROM advance_entries
        WHERE staffId = :staffId AND date >= :startDate AND date <= :endDate
        """
    )
    suspend fun getTotalForStaffInRange(
        staffId: Long,
        startDate: LocalDate,
        endDate: LocalDate
    ): Long

    @Query(
        """
        SELECT COALESCE(SUM(amountMinor), 0) FROM advance_entries
        WHERE staffId = :staffId AND date >= :startDate AND date <= :endDate
        """
    )
    fun observeTotalForStaffInRange(
        staffId: Long,
        startDate: LocalDate,
        endDate: LocalDate
    ): Flow<Long>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: AdvanceEntryEntity): Long

    @Update
    suspend fun update(entry: AdvanceEntryEntity)

    @Query("DELETE FROM advance_entries WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface OvertimeDao {
    @Query(
        """
        SELECT * FROM overtime_entries
        WHERE staffId = :staffId AND date >= :startDate AND date <= :endDate
        ORDER BY date DESC, id DESC
        """
    )
    fun observeForStaffInRange(
        staffId: Long,
        startDate: LocalDate,
        endDate: LocalDate
    ): Flow<List<OvertimeEntryEntity>>

    @Query(
        """
        SELECT COALESCE(SUM(otMinutes), 0) FROM overtime_entries
        WHERE staffId = :staffId AND date >= :startDate AND date <= :endDate
        """
    )
    suspend fun getTotalMinutesForStaffInRange(
        staffId: Long,
        startDate: LocalDate,
        endDate: LocalDate
    ): Int

    @Query(
        """
        SELECT COALESCE(SUM(otMinutes), 0) FROM overtime_entries
        WHERE staffId = :staffId AND date >= :startDate AND date <= :endDate
        """
    )
    fun observeTotalMinutesForStaffInRange(
        staffId: Long,
        startDate: LocalDate,
        endDate: LocalDate
    ): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: OvertimeEntryEntity): Long

    @Update
    suspend fun update(entry: OvertimeEntryEntity)

    @Query("DELETE FROM overtime_entries WHERE id = :id")
    suspend fun deleteById(id: Long)
}
