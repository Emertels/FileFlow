package com.fileflow.core.data

import android.content.ContentValues
import com.fileflow.core.model.HistoryEntry
import com.fileflow.core.model.TransferDirection
import com.fileflow.core.model.TransferState
import com.fileflow.core.model.TrustedDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import com.fileflow.core.model.FileMeta
import com.fileflow.core.transport.PendingState
import com.fileflow.core.transport.PendingStore
import com.fileflow.core.transport.TrustedStore

/** Implementação de [TrustedStore] sobre o SQLite local. */
class TrustedDeviceStore(private val db: AppDb) : TrustedStore {

    override fun all(): List<TrustedDevice> {
        val out = ArrayList<TrustedDevice>()
        db.readableDatabase.rawQuery(
            "SELECT device_id, name, fingerprint, paired_at, last_seen, favorite, custom_name FROM trusted_devices ORDER BY favorite DESC, last_seen DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    TrustedDevice(
                        deviceId = c.getString(0),
                        name = c.getString(6) ?: c.getString(1),
                        fingerprint = c.getString(2),
                        pairedAt = c.getLong(3),
                        lastSeen = c.getLong(4),
                        favorite = c.getInt(5) == 1,
                    )
                )
            }
        }
        return out
    }

    override fun upsert(device: TrustedDevice) {
        db.writableDatabase.insertWithOnConflict(
            "trusted_devices",
            null,
            ContentValues().apply {
                put("device_id", device.deviceId)
                put("name", device.name)
                put("fingerprint", device.fingerprint)
                put("paired_at", device.pairedAt)
                put("last_seen", device.lastSeen)
                put("favorite", if (device.favorite) 1 else 0)
            },
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    override fun findByFingerprint(fingerprint: String): TrustedDevice? =
        all().firstOrNull { it.fingerprint.equals(fingerprint, ignoreCase = true) }

    override fun remove(deviceId: String) {
        db.writableDatabase.delete("trusted_devices", "device_id = ?", arrayOf(deviceId))
    }

    fun setFavorite(deviceId: String, favorite: Boolean) {
        db.writableDatabase.execSQL(
            "UPDATE trusted_devices SET favorite = ? WHERE device_id = ?",
            arrayOf(if (favorite) 1 else 0, deviceId),
        )
    }

    fun rename(deviceId: String, name: String) {
        db.writableDatabase.execSQL(
            "UPDATE trusted_devices SET custom_name = ? WHERE device_id = ?",
            arrayOf(name, deviceId),
        )
    }

    fun touch(deviceId: String) {
        db.writableDatabase.execSQL(
            "UPDATE trusted_devices SET last_seen = ? WHERE device_id = ?",
            arrayOf(System.currentTimeMillis(), deviceId),
        )
    }
}

/** Implementação de [PendingStore] para retomada de transferências. */
class SqlitePendingStore(private val db: AppDb) : PendingStore {

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val filesSerializer = ListSerializer(FileMeta.serializer())
    private val mapSerializer = MapSerializer(kotlinx.serialization.serializer<String>(), kotlinx.serialization.serializer<Long>())

    override fun save(state: PendingState) {
        db.writableDatabase.insertWithOnConflict(
            "pending_transfers",
            null,
            ContentValues().apply {
                put("transfer_id", state.transferId)
                put("peer_id", state.peerId)
                put("peer_name", state.peerName)
                put("direction", state.direction)
                put("files_json", json.encodeToString(filesSerializer, state.files))
                put("confirmed_json", json.encodeToString(mapSerializer, state.confirmed))
                put("updated_at", state.updatedAt)
            },
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    override fun get(transferId: String): PendingState? {
        db.readableDatabase.rawQuery(
            "SELECT transfer_id, peer_id, peer_name, direction, files_json, confirmed_json, updated_at FROM pending_transfers WHERE transfer_id = ?",
            arrayOf(transferId),
        ).use { c ->
            if (c.moveToFirst()) {
                return PendingState(
                    transferId = c.getString(0),
                    peerId = c.getString(1),
                    peerName = c.getString(2),
                    direction = c.getString(3),
                    files = json.decodeFromString(filesSerializer, c.getString(4)),
                    confirmed = json.decodeFromString(mapSerializer, c.getString(5)),
                    updatedAt = c.getLong(6),
                )
            }
        }
        return null
    }

    override fun remove(transferId: String) {
        db.writableDatabase.delete("pending_transfers", "transfer_id = ?", arrayOf(transferId))
    }

    fun all(): List<PendingState> {
        val out = ArrayList<PendingState>()
        db.readableDatabase.rawQuery(
            "SELECT transfer_id, peer_id, peer_name, direction, files_json, confirmed_json, updated_at FROM pending_transfers",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    PendingState(
                        transferId = c.getString(0),
                        peerId = c.getString(1),
                        peerName = c.getString(2),
                        direction = c.getString(3),
                        files = json.decodeFromString(filesSerializer, c.getString(4)),
                        confirmed = json.decodeFromString(mapSerializer, c.getString(5)),
                        updatedAt = c.getLong(6),
                    )
                )
            }
        }
        return out
    }
}

/** Histórico de transferências. */
class HistoryStore(private val db: AppDb) {

    fun add(entry: HistoryEntry) {
        db.writableDatabase.insert(
            "history",
            null,
            ContentValues().apply {
                put("id", entry.id)
                put("direction", entry.direction.name)
                put("peer_id", entry.peerId)
                put("peer_name", entry.peerName)
                put("file_count", entry.fileCount)
                put("total_bytes", entry.totalBytes)
                put("state", entry.state.name)
                put("started_at", entry.startedAt)
                put("finished_at", entry.finishedAt)
                put("location", entry.location)
            },
        )
    }

    fun recent(limit: Int = 100): List<HistoryEntry> {
        val out = ArrayList<HistoryEntry>()
        db.readableDatabase.rawQuery(
            "SELECT id, direction, peer_id, peer_name, file_count, total_bytes, state, started_at, finished_at, location FROM history ORDER BY finished_at DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    HistoryEntry(
                        id = c.getString(0),
                        direction = TransferDirection.valueOf(c.getString(1)),
                        peerId = c.getString(2),
                        peerName = c.getString(3),
                        fileCount = c.getInt(4),
                        totalBytes = c.getLong(5),
                        state = TransferState.valueOf(c.getString(6)),
                        startedAt = c.getLong(7),
                        finishedAt = c.getLong(8),
                        location = c.getString(9),
                    )
                )
            }
        }
        return out
    }

    fun clear() {
        db.writableDatabase.delete("history", null, null)
    }
}
