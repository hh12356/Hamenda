package io.github.hh12356.hamenda.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/** 单文件 JSON 存储：数据量小，读写全在主线程，保持简单。 */
class Store(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }
    private val file = File(context.filesDir, "hamenda.json")

    var data: AppData by mutableStateOf(load())
        private set

    private fun normalizeBlock(b: CourseBlock): CourseBlock {
        val active = b.activeWeeks()
        return if (active.isEmpty()) b else b.withWeeks(active)
    }

    private fun load(): AppData = try {
        val raw = if (file.exists()) json.decodeFromString<AppData>(file.readText()) else AppData()
        // 早期导入是追加，重复导入会留下叠在一起的同一节课；这种叠影会挡着拖动，读进来时去掉。
        val cleaned = raw.blocks
            .filter { it.dayOfWeek in 1..7 && it.endMin > it.startMin && it.activeWeeks().isNotEmpty() }
            .map(::normalizeBlock)
            .distinctBy {
                listOf(
                    it.name, it.teacher, it.location, it.dayOfWeek,
                    it.startMin, it.endMin, it.startWeek, it.endWeek, it.skippedWeeks
                )
            }
        raw.copy(blocks = cleaned)
    } catch (e: Exception) {
        AppData()
    }

    // 先写临时文件再改名，避免崩溃留下半个文件。
    private fun save() {
        val tmp = File(context.filesDir, "hamenda.json.tmp")
        tmp.writeText(json.encodeToString(data))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    fun update(transform: (AppData) -> AppData) {
        data = transform(data)
        save()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) =
        update { it.copy(settings = transform(it.settings)) }

    fun upsertBlock(block: CourseBlock) = update { d ->
        val index = d.blocks.indexOfFirst { it.id == block.id }
        val blocks = if (index >= 0) {
            d.blocks.toMutableList().also { it[index] = block }
        } else {
            d.blocks + block
        }
        d.copy(blocks = blocks)
    }

    /** 从教务导入整份替换，不再追加。 */
    fun replaceBlocks(blocks: List<CourseBlock>) = update { d -> d.copy(blocks = blocks) }

    fun clearBlocks() = update { it.copy(blocks = emptyList()) }

    fun deleteBlock(id: Long) = update { d -> d.copy(blocks = d.blocks.filterNot { it.id == id }) }

    /** 只删这一周的这一节，若已无剩余周次则直接移除该块。 */
    fun skipWeek(block: CourseBlock, week: Int) {
        val remaining = block.activeWeeks() - week
        if (remaining.isEmpty()) deleteBlock(block.id)
        else upsertBlock(block.withWeeks(remaining))
    }

    fun deleteByName(name: String) = update { d -> d.copy(blocks = d.blocks.filterNot { it.name == name }) }

    fun exportJson(): String = json.encodeToString(data)

    fun importJson(text: String): Boolean = try {
        val parsed = json.decodeFromString<AppData>(text)
        val s = parsed.settings
        val settingsValid =
            s.dayStartMin in 0..(24 * 60 - 60) &&
                s.dayEndMin in (s.dayStartMin + 60)..(24 * 60) &&
                s.themeMode in 0..2 &&
                s.leftLabelMode in 0..2 &&
                s.accent >= 0 &&
                (s.semesterStart.isBlank() || runCatching { LocalDate.parse(s.semesterStart) }.isSuccess)
        val blocksValid = parsed.blocks.all { b ->
            b.dayOfWeek in 1..7 &&
                b.startMin in 0 until (24 * 60) &&
                b.endMin in (b.startMin + 1)..(24 * 60) &&
                b.startWeek in 1..200 &&
                b.endWeek in b.startWeek..200 &&
                b.activeWeeks().isNotEmpty()
        }
        if (!settingsValid || !blocksValid) {
            false
        } else {
            var nextId = System.nanoTime()
            val seenIds = HashSet<Long>()
            val normalized = parsed.blocks.map { b ->
                val norm = normalizeBlock(b)
                if (norm.id != 0L && seenIds.add(norm.id)) norm
                else norm.copy(id = nextId++)
            }
            data = parsed.copy(blocks = normalized)
            save()
            true
        }
    } catch (e: Exception) {
        false
    }
}
