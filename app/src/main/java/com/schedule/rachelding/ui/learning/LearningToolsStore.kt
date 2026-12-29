package com.schedule.rachelding.ui.learning

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Keep the shared question bank on-device. A failed read must not replace it with an empty one. */
internal class LearningToolsStore(context: Context) {
    private val bank = AtomicFile(File(context.noBackupFilesDir, "learning-questions.json"))

    private fun read(): List<LearningItem> {
        val data = try {
            bank.readFully()
        } catch (e: FileNotFoundException) {
            if (bank.baseFile.exists() || File(bank.baseFile.path + ".bak").exists()) throw e
            return emptyList()
        }
        val items = codec.decodeFromString<List<LearningItem>>(data.decodeToString())
        check(items.size <= LearningBank.MAX_ROWS && items.distinctBy { it.id }.size == items.size)
        return items
    }

    suspend fun load(): List<LearningItem> = withContext(Dispatchers.IO) {
        lock.withLock { read() }
    }

    suspend fun commit(old: List<LearningItem>, next: List<LearningItem>) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (read() != old) throw IOException("stale question bank")
            val data = codec.encodeToString(next).encodeToByteArray()
            val stream = bank.startWrite()
            try {
                stream.write(data)
                bank.finishWrite(stream)
            } catch (e: Throwable) {
                bank.failWrite(stream)
                throw e
            }
            if (!bank.readFully().contentEquals(data)) throw IOException("question bank verification failed")
        }
    }

    private companion object {
        val lock = Mutex()
        val codec = Json { encodeDefaults = true }
    }
}
