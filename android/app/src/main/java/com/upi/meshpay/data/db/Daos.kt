package com.upi.meshpay.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY vpa ASC")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY vpa ASC")
    suspend fun getAllAccounts(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE vpa = :vpa LIMIT 1")
    suspend fun findByVpa(vpa: String): AccountEntity?

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(accounts: List<AccountEntity>)

    @Query("DELETE FROM accounts")
    suspend fun clearAll()
}

@Dao
interface PaymentRequestDao {
    @Query("SELECT * FROM payment_requests ORDER BY createdAt DESC")
    fun observePaymentRequests(): Flow<List<PaymentRequestEntity>>

    @Query("SELECT * FROM payment_requests WHERE paymentId = :paymentId LIMIT 1")
    suspend fun findById(paymentId: String): PaymentRequestEntity?

    @Query("SELECT * FROM payment_requests WHERE paymentId = :paymentId LIMIT 1")
    fun observeById(paymentId: String): Flow<PaymentRequestEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(request: PaymentRequestEntity)

    @Query("DELETE FROM payment_requests")
    suspend fun clearAll()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY createdAt DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE packetHash = :packetHash LIMIT 1")
    suspend fun findByPacketHash(packetHash: String): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(tx: TransactionEntity)

    @Query("DELETE FROM transactions")
    suspend fun clearAll()
}

@Dao
interface LedgerEntryDao {
    @Query("SELECT * FROM ledger_entries ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<LedgerEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entries: List<LedgerEntryEntity>)

    @Query("DELETE FROM ledger_entries")
    suspend fun clearAll()
}

@Dao
interface IdempotencyDao {
    @Query("SELECT * FROM idempotency_keys WHERE keyHash = :keyHash LIMIT 1")
    suspend fun findByHash(keyHash: String): IdempotencyKeyEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertClaim(entity: IdempotencyKeyEntity)

    @Query("UPDATE idempotency_keys SET state = :state WHERE keyHash = :keyHash")
    suspend fun updateState(keyHash: String, state: String)

    @Query("DELETE FROM idempotency_keys")
    suspend fun clearAll()
}

@Dao
interface MeshPacketDao {
    @Query("SELECT * FROM mesh_packets ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MeshPacketEntity>>

    @Query("SELECT * FROM mesh_packets WHERE packetHash = :packetHash LIMIT 1")
    suspend fun findByHash(packetHash: String): MeshPacketEntity?

    @Query("SELECT * FROM mesh_packets WHERE status IN ('PENDING', 'ERROR') ORDER BY createdAt ASC")
    suspend fun getPendingForUpload(): List<MeshPacketEntity>

    @Query("SELECT * FROM mesh_packets WHERE status IN ('PENDING', 'UPLOADING', 'ERROR', 'SETTLED') ORDER BY createdAt DESC")
    suspend fun getShareable(): List<MeshPacketEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(packet: MeshPacketEntity)

    @Update
    suspend fun update(packet: MeshPacketEntity)

    @Query("DELETE FROM mesh_packets WHERE packetHash = :packetHash")
    suspend fun deleteByHash(packetHash: String)

    @Query("DELETE FROM mesh_packets")
    suspend fun clearAll()
}

@Dao
interface BridgeUploadDao {
    @Query("SELECT * FROM bridge_uploads ORDER BY receivedAt DESC")
    fun observeAll(): Flow<List<BridgeUploadEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(upload: BridgeUploadEntity)

    @Query("DELETE FROM bridge_uploads")
    suspend fun clearAll()
}
