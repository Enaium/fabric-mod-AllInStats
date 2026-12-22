/*
 * Copyright (c) 2026 Enaium
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package cn.enaium.allinstats

import cn.enaium.allinstats.db.BucketKey
import cn.enaium.allinstats.db.StatsDatabase
import cn.enaium.allinstats.db.StatsRecorder
import cn.enaium.allinstats.i18n.I18n
import cn.enaium.allinstats.model.StatSource
import cn.enaium.allinstats.model.StatType
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The entry point of the statistics. The game side (every Minecraft version has its own module)
 * reports the plain events to this object and everything else - storage, aggregation and the
 * interface - is version independent.
 *
 * @author Enaium
 */
object AllInStats {
    const val MOD_ID = "allinstats"

    private val recorder = StatsRecorder()
    private val opened = AtomicBoolean(false)
    private val flushScheduled = AtomicBoolean(false)

    /**
     * Players that are already stored in the database, they are registered once per world.
     */
    private val knownPlayers = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var database: StatsDatabase? = null

    /**
     * The world the running server belongs to, `null` while no world is loaded.
     */
    @Volatile
    var worldId: String? = null
        private set

    @Volatile
    var worldName: String = ""
        private set

    /**
     * Database work is executed one statement at a time, off the game thread.
     */
    lateinit var io: ExecutorService
        private set

    /**
     * Exports are written on their own thread, drawing an image can never hold back the interface.
     */
    lateinit var exporter: ExecutorService
        private set

    /**
     * Why the database could not be opened, shown by the interface.
     */
    @Volatile
    var openError: String? = null
        private set

    val db: StatsDatabase? get() = database

    val isReady: Boolean get() = database != null

    /**
     * Opens `<game directory>/allinstats/stats.mv.db`. Called by the game side before the first
     * counter is written or the interface is opened; calling it more than once does nothing.
     */
    @JvmStatic
    fun initialize(gameDir: Path): Boolean {
        if (!opened.compareAndSet(false, true)) {
            return true
        }
        // the interface can export the chart as an image; on macOS the toolkit of the image has to
        // be switched to the headless mode before anything touches it, the game owns the main
        // thread there and the toolkit would wait for it forever
        if (System.getProperty("os.name").lowercase().contains("mac")) {
            System.setProperty("java.awt.headless", "true")
        }
        return try {
            val directory = gameDir.resolve(MOD_ID)
            Files.createDirectories(directory)
            database = StatsDatabase("jdbc:h2:file:${directory.resolve("stats").toAbsolutePath()}")
            io = Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "AllInStats IO").apply { isDaemon = true }
            }
            exporter = Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "AllInStats Export").apply { isDaemon = true }
            }
            Runtime.getRuntime().addShutdownHook(Thread { shutdown() })
            openError = null
            true
        } catch (error: Throwable) {
            database = null
            opened.set(false)
            openError = error.message ?: error.toString()
            System.err.println("[AllInStats] cannot open the statistics database: $error")
            val java = System.getProperty("java.specification.version") ?: ""
            if (java.startsWith("1.") || java.toIntOrNull()?.let { it < 11 } == true) {
                System.err.println(
                    "[AllInStats] the H2 database of fabric-database-h2 needs Java 11 or newer, " +
                        "this game runs on Java $java"
                )
            }
            false
        }
    }

    /**
     * Called when a world (save) starts.
     */
    @JvmStatic
    fun world(id: String, name: String) {
        if (worldId != id) {
            knownPlayers.clear()
        }
        worldId = id
        worldName = name
        if (database != null) {
            io.execute { database?.ensureWorld(id, name) }
        }
    }

    /**
     * Called when a player is known to the running server.
     */
    @JvmStatic
    fun player(uuid: String, name: String) {
        val world = worldId ?: return
        if (database == null) {
            return
        }
        val key = "$world/$uuid"
        if (!knownPlayers.add(key)) {
            return
        }
        io.execute { database?.ensurePlayer(world, uuid, name) }
    }

    /**
     * Adds one (or more) event to the counter of the current minute.
     */
    @JvmStatic
    @JvmOverloads
    fun record(
        type: StatType,
        key: String,
        source: StatSource = StatSource.NONE,
        amount: Long = 1L,
        playerUuid: String = "",
    ) {
        val world = worldId ?: return
        if (database == null) {
            return
        }
        var count = amount
        val now = System.currentTimeMillis()
        if (type == StatType.ITEM_ACQUIRED && count > 0L) {
            if (source == StatSource.FISHING) {
                creditFishing(world, playerUuid, key, count, now)
            } else if (source == StatSource.PICKUP) {
                // a fishing catch is spawned as an item entity and picked up a moment later, the
                // pickup of the catch must not be counted a second time
                count -= consumeFishing(world, playerUuid, key, count, now)
                if (count <= 0L) {
                    return
                }
            }
        }
        recorder.record(
            BucketKey(
                worldId = world,
                playerUuid = playerUuid,
                type = type.id,
                statKey = key,
                source = source.id,
                bucket = 0L,
            ),
            count,
            now,
        )
    }

    /**
     * Counts the catches of a fishing rod that are still lying around to be picked up.
     */
    private class FishingLoot(var amount: Long, val expiresAt: Long)

    private val fishingLoot = HashMap<String, FishingLoot>()
    private val fishingLock = Any()

    private fun creditFishing(worldId: String, playerUuid: String, key: String, amount: Long, now: Long) {
        synchronized(fishingLock) {
            val iterator = fishingLoot.entries.iterator()
            while (iterator.hasNext()) {
                if (iterator.next().value.expiresAt < now) {
                    iterator.remove()
                }
            }
            val id = "$worldId|$playerUuid|$key"
            val credit = fishingLoot[id]
            if (credit == null) {
                fishingLoot[id] = FishingLoot(amount, now + FISHING_LOOT_MILLIS)
            } else {
                credit.amount += amount
                fishingLoot[id] = FishingLoot(credit.amount, now + FISHING_LOOT_MILLIS)
            }
        }
    }

    /**
     * @return the amount of the pickup that was already counted as a fishing catch.
     */
    private fun consumeFishing(worldId: String, playerUuid: String, key: String, amount: Long, now: Long): Long {
        synchronized(fishingLock) {
            val id = "$worldId|$playerUuid|$key"
            val credit = fishingLoot[id] ?: return 0L
            if (credit.expiresAt < now) {
                fishingLoot.remove(id)
                return 0L
            }
            val taken = minOf(amount, credit.amount)
            credit.amount -= taken
            if (credit.amount <= 0L) {
                fishingLoot.remove(id)
            }
            return taken
        }
    }

    /**
     * How long a fishing catch is remembered for its pickup.
     */
    private const val FISHING_LOOT_MILLIS = 120_000L

    /**
     * Called on every server tick; the passed minutes are written in the background.
     */
    @JvmStatic
    fun tick() {
        flush(false)
    }

    private fun flush(force: Boolean) {
        if (database == null || !::io.isInitialized || io.isShutdown) {
            return
        }
        if (!force && !recorder.due(System.currentTimeMillis())) {
            return
        }
        // one pending write is enough, it takes every counter that is waiting when it runs
        if (!flushScheduled.compareAndSet(false, true)) {
            return
        }
        runCatching {
            io.execute {
                flushScheduled.set(false)
                writePending()
            }
        }.onFailure { flushScheduled.set(false) }
    }

    /**
     * Writes the waiting counters. It only runs on the io thread, so two writes can never take the
     * same counter and the database is never written from two threads at once.
     */
    private fun writePending() {
        val db = database ?: return
        val rows = recorder.take(System.currentTimeMillis())
        if (rows.isEmpty()) {
            return
        }
        // a failed write keeps the counters, they are written again with the next flush
        runCatching { db.addCounters(rows) }
            .onSuccess { recorder.written(rows) }
            .onFailure { System.err.println("[AllInStats] cannot write the counters: $it") }
    }

    /**
     * Number of counters that are still in memory.
     */
    @JvmStatic
    fun pending(): Int = recorder.pending()

    /**
     * Writes everything that is still in memory, used when the world stops.
     */
    @JvmStatic
    fun flushNow() {
        flush(true)
    }

    /**
     * Writes the counters that are still in memory on the calling thread, so that a reader (the
     * interface for example) sees them right away. Only a few rows are written at a time.
     */
    @JvmStatic
    fun flushBlocking() {
        if (database == null || !::io.isInitialized || io.isShutdown) {
            return
        }
        // the write is queued on the io thread as well, waiting for it also waits for the writes
        // that were queued before it
        runCatching { io.submit { writePending() }.get() }
            .onFailure { System.err.println("[AllInStats] cannot write the counters: $it") }
    }

    /**
     * The last chance to write the counters, the game is going down and there is no time left for
     * the background thread.
     */
    private fun shutdown() {
        if (database != null && ::io.isInitialized && !io.isShutdown) {
            runCatching { io.submit { writePending() }.get(10, TimeUnit.SECONDS) }
                .onFailure { System.err.println("[AllInStats] cannot write the counters: $it") }
            io.shutdown()
            io.awaitTermination(10, TimeUnit.SECONDS)
        }
        if (::exporter.isInitialized && !exporter.isShutdown) {
            exporter.shutdown()
            exporter.awaitTermination(10, TimeUnit.SECONDS)
        }
    }

    /**
     * The selected language of the game, it names the objects with the translations of the game.
     */
    @Volatile
    var gameLanguage: String = ""
        private set

    /**
     * The language of the interface, set by the game side from the selected Minecraft language.
     */
    @JvmStatic
    fun language(code: String) {
        gameLanguage = code
        if (I18n.languages.contains(code)) {
            I18n.setLanguage(code)
        } else {
            I18n.setLanguage(if (code.startsWith("zh")) "zh_cn" else "en_us")
        }
    }
}
