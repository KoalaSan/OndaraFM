package com.buddyapps.ondarafm

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

val Context.ondaraSettings by preferencesDataStore("ondara")

data class Options(
    val region: Int = 0,
    val theme: Int = 0,
    val clock: Int = 0,
    val keepOn: Boolean = false,
    val carOnStart: Boolean = true,
    val autoScan: Boolean = false,
    val frequency: Int = 87_500,
    val onlineStation: String? = null,
)

object Settings {
    val region = intPreferencesKey("region")
    val theme = intPreferencesKey("theme")
    val clock = intPreferencesKey("clock")
    val keepOn = booleanPreferencesKey("keepOn")
    val carOnStart = booleanPreferencesKey("carOnStart")
    val autoScan = booleanPreferencesKey("autoScan")
    val frequency = intPreferencesKey("frequency")
    val station = stringPreferencesKey("widgetStation")
    val onlineStation = stringPreferencesKey("onlineStation")

    fun options(p: Preferences) = Options(
        p[region]?.coerceIn(0, 2) ?: 0, p[theme]?.coerceIn(0, 3) ?: 0,
        p[clock]?.coerceIn(0, 2) ?: 0, p[keepOn] ?: false, p[carOnStart] ?: true,
        p[autoScan] ?: false,
        p[frequency] ?: 87_500, p[onlineStation],
    )
}

@Entity
data class Station(
    @PrimaryKey val frequency: Int,
    val manual: String? = null,
    val rds: String? = null,
    val favorite: Boolean = false,
    val position: Int = 0,
    val visited: Long = 0,
    val discovered: Long = 0,
    val listName: String? = null,
)

@Dao
interface Stations {
    @Query("SELECT * FROM Station ORDER BY frequency") fun observe(): Flow<List<Station>>
    @Query("SELECT * FROM Station WHERE frequency = :frequency") suspend fun find(frequency: Int): Station?
    @Query("SELECT COALESCE(MAX(position), 0) FROM Station WHERE favorite = 1") suspend fun lastPosition(): Int
    @Upsert suspend fun upsert(station: Station)
    @Query("SELECT * FROM Station WHERE favorite = 1 ORDER BY position, frequency") suspend fun favorites(): List<Station>

    @Transaction
    suspend fun favorite(frequency: Int) {
        val station = find(frequency) ?: Station(frequency)
        upsert(station.copy(favorite = !station.favorite, position = if (station.favorite) 0 else lastPosition() + 1))
    }

    @Transaction
    suspend fun saveFavorite(frequency: Int, name: String?, list: String?) {
        val station = find(frequency) ?: Station(frequency)
        val position = if (station.favorite) station.position else lastPosition() + 1
        upsert(station.copy(manual = name, listName = list, favorite = true, position = position))
    }

    @Transaction
    suspend fun move(frequency: Int, by: Int) {
        val ordered = favorites().toMutableList()
        val from = ordered.indexOfFirst { it.frequency == frequency }
        val to = from + by
        if (from < 0 || to !in ordered.indices) return
        ordered.add(to, ordered.removeAt(from))
        ordered.forEachIndexed { index, station -> upsert(station.copy(position = index + 1)) }
    }

    @Transaction
    suspend fun label(frequency: Int, name: String?, list: String?) {
        val station = find(frequency) ?: Station(frequency)
        upsert(station.copy(manual = name, listName = list))
    }

    @Transaction
    suspend fun capture(frequency: Int, rds: String? = null, discovered: Boolean = false) {
        val now = System.currentTimeMillis()
        val station = find(frequency) ?: Station(frequency)
        upsert(station.copy(rds = rds ?: station.rds, visited = if (discovered) station.visited else now,
            discovered = if (discovered) now else station.discovered))
    }
}

@Database(entities = [Station::class], version = 1, exportSchema = false)
abstract class OndaraDatabase : RoomDatabase() {
    abstract fun stations(): Stations
}

fun exportStations(stations: List<Station>, csv: Boolean): String {
    if (!csv) return JSONArray(stations.map { station ->
        JSONObject().put("frequencyKHz", station.frequency).put("manual", station.manual ?: JSONObject.NULL)
            .put("rds", station.rds ?: JSONObject.NULL).put("favorite", station.favorite)
            .put("position", station.position).put("list", station.listName ?: JSONObject.NULL)
            .put("visited", station.visited).put("discovered", station.discovered)
    }).toString(2)
    fun quoted(value: String?) = "\"" + value.orEmpty().replace("\"", "\"\"") + "\""
    return buildString {
        appendLine("frequency_kHz,manual,rds,favorite,position,list,visited,discovered")
        for (station in stations) {
            appendLine(listOf(station.frequency, quoted(station.manual), quoted(station.rds), station.favorite,
                station.position, quoted(station.listName), station.visited, station.discovered).joinToString(","))
        }
    }
}

class WaveRecording(val file: File) : AutoCloseable {
    private val stream = RandomAccessFile(file, "rw")
    private val buffer = ByteBuffer.allocate(16_384).order(ByteOrder.LITTLE_ENDIAN)
    private var bytes = 0
    private var closed = false

    init { stream.setLength(0); stream.write(ByteArray(44)) }

    @Synchronized
    fun write(samples: ShortArray, length: Int) {
        if (closed || length <= 0 || bytes > Int.MAX_VALUE - 44 - length * 2) return
        buffer.clear()
        for (index in 0 until length) buffer.putShort(samples[index])
        stream.write(buffer.array(), 0, buffer.position())
        bytes += length * 2
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        try {
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray()).putInt(bytes + 36).put("WAVEfmt ".toByteArray()).putInt(16)
            header.putShort(1).putShort(2).putInt(48_000).putInt(192_000).putShort(4).putShort(16)
            header.put("data".toByteArray()).putInt(bytes)
            stream.seek(0)
            stream.write(header.array())
        } finally { stream.close() }
    }
}
