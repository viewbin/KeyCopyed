package copyed.key.app

/** Состояние редактора узора: управляющие точки на выбранной (режущей) грани. */
class PatternState(
    val step: Float,
    var top: FloatArray,
    var bot: FloatArray,
    val oTop: FloatArray,
    val oBot: FloatArray,
    var edge: Int
) {
    var zoneA = 0
    var zoneB = 0
    var n = 12
    var idx = IntArray(0)
    var ctrl = FloatArray(0)
    var sel = 0
    val last: Int get() = top.size - 1

    fun arr(): FloatArray = if (edge == 0) top else bot

    fun rebuild() {
        zoneA = zoneA.coerceIn(0, maxOf(0, last - 1))
        zoneB = zoneB.coerceIn(zoneA + 1, last)
        n = n.coerceIn(2, maxOf(2, zoneB - zoneA + 1))
        val a = arr()
        val cnt = n
        idx = IntArray(cnt) { zoneA + Math.round(it.toFloat() * (zoneB - zoneA) / (cnt - 1)) }
        ctrl = FloatArray(cnt) { a[idx[it]] }
        sel = sel.coerceIn(0, cnt - 1)
    }

    /** Перерисовывает отрезки грани, прилегающие к точке j (линейно между управляющими точками). */
    fun applyAround(j: Int) {
        val a = arr()
        for (s in maxOf(0, j - 1)..minOf(n - 2, j)) {
            val i0 = idx[s]
            val i1 = idx[s + 1]
            for (i in i0..i1) {
                val t = if (i1 == i0) 0f else (i - i0).toFloat() / (i1 - i0)
                a[i] = ctrl[s] + (ctrl[s + 1] - ctrl[s]) * t
            }
        }
    }
}
