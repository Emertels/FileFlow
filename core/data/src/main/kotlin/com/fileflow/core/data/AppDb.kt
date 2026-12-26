package com.fileflow.core.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Banco local do FileFlow: histórico, dispositivos confiáveis e pendentes. */
class AppDb(context: Context) :
    SQLiteOpenHelper(context, "fileflow.db", null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE history (
                id TEXT PRIMARY KEY,
                direction TEXT NOT NULL,
                peer_id TEXT NOT NULL,
                peer_name TEXT NOT NULL,
                file_count INTEGER NOT NULL,
                total_bytes INTEGER NOT NULL,
                state TEXT NOT NULL,
                started_at INTEGER NOT NULL,
                finished_at INTEGER NOT NULL,
                location TEXT
            )
            """
        )
        db.execSQL("CREATE INDEX idx_history_finished ON history(finished_at DESC)")

        db.execSQL(
            """
            CREATE TABLE trusted_devices (
                device_id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                fingerprint TEXT NOT NULL UNIQUE,
                paired_at INTEGER NOT NULL,
                last_seen INTEGER NOT NULL,
                favorite INTEGER NOT NULL DEFAULT 0,
                custom_name TEXT
            )
            """
        )

        db.execSQL(
            """
            CREATE TABLE pending_transfers (
                transfer_id TEXT PRIMARY KEY,
                peer_id TEXT NOT NULL,
                peer_name TEXT NOT NULL,
                direction TEXT NOT NULL,
                files_json TEXT NOT NULL,
                confirmed_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 — nada a migrar ainda.
    }

    companion object {
        const val DB_VERSION = 1
    }
}
