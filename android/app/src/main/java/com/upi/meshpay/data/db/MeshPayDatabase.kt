package com.upi.meshpay.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AccountEntity::class,
        PaymentRequestEntity::class,
        TransactionEntity::class,
        LedgerEntryEntity::class,
        IdempotencyKeyEntity::class,
        MeshPacketEntity::class,
        BridgeUploadEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MeshPayDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun paymentRequestDao(): PaymentRequestDao
    abstract fun transactionDao(): TransactionDao
    abstract fun ledgerEntryDao(): LedgerEntryDao
    abstract fun idempotencyDao(): IdempotencyDao
    abstract fun meshPacketDao(): MeshPacketDao
    abstract fun bridgeUploadDao(): BridgeUploadDao

    companion object {
        @Volatile
        private var instance: MeshPayDatabase? = null

        fun getInstance(context: Context): MeshPayDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MeshPayDatabase::class.java,
                    "meshpay.db"
                ).build().also { instance = it }
            }
        }
    }
}
