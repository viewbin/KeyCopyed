package copyed.key.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Слепок ключа: силуэт, выровненный вдоль оси. Для каждой позиции i (шаг stepMm вдоль ключа,
 * голова слева) хранятся координаты верхней и нижней грани в мм (ось Y направлена вниз).
 */
class KeyProfile(
    var id: String,
    var name: String,
    var createdAt: Long,
    var stepMm: Float,
    var top: FloatArray,
    var bot: FloatArray,
    var edge: Int // 0 — режущая грань сверху, 1 — снизу
) {
    val lengthMm: Float get() = (top.size - 1) * stepMm

    fun maxV(): Float {
        var m = 0f
        for (v in bot) if (v > m) m = v
        return m
    }

    fun maxThickness(): Float {
        var m = 0f
        for (i in top.indices) m = maxOf(m, bot[i] - top[i])
        return m
    }

    /** Сдвигает координаты так, чтобы самая верхняя точка была в 0. */
    fun normalize() {
        var mn = Float.MAX_VALUE
        for (v in top) if (v < mn) mn = v
        for (v in bot) if (v < mn) mn = v
        for (i in top.indices) { top[i] -= mn; bot[i] -= mn }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("createdAt", createdAt)
        put("stepMm", stepMm.toDouble())
        put("edge", edge)
        val t = JSONArray(); for (v in top) t.put(v.toDouble()); put("top", t)
        val b = JSONArray(); for (v in bot) b.put(v.toDouble()); put("bot", b)
    }

    companion object {
        fun fromJson(o: JSONObject): KeyProfile {
            val t = o.getJSONArray("top")
            val b = o.getJSONArray("bot")
            return KeyProfile(
                o.getString("id"), o.getString("name"), o.getLong("createdAt"),
                o.getDouble("stepMm").toFloat(),
                FloatArray(t.length()) { t.getDouble(it).toFloat() },
                FloatArray(b.length()) { b.getDouble(it).toFloat() },
                o.optInt("edge", 0)
            )
        }
    }
}

object Store {
    private fun dir(c: Context): File = File(c.filesDir, "keys").apply { mkdirs() }

    fun list(c: Context): List<KeyProfile> {
        val files = dir(c).listFiles() ?: return emptyList()
        val out = ArrayList<KeyProfile>()
        for (f in files) {
            if (f.extension != "json") continue
            try { out.add(KeyProfile.fromJson(JSONObject(f.readText()))) } catch (_: Exception) {}
        }
        out.sortByDescending { it.createdAt }
        return out
    }

    fun load(c: Context, id: String): KeyProfile? {
        val f = File(dir(c), "$id.json")
        if (!f.exists()) return null
        return try { KeyProfile.fromJson(JSONObject(f.readText())) } catch (_: Exception) { null }
    }

    fun save(c: Context, p: KeyProfile) {
        File(dir(c), "${p.id}.json").writeText(p.toJson().toString())
    }

    fun delete(c: Context, id: String) {
        File(dir(c), "$id.json").delete()
    }
}
