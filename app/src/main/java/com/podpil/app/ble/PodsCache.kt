package com.podpil.app.ble

import android.content.Context

/** Son ayrıntılı pil durumunu cihazda saklar. */
object PodsCache {
    private const val KEY = "last_status"

    fun save(context: Context, s: PodsStatus, time: Long) {
        val v = listOf(
            s.model.id, enc(s.left.level), b(s.left.charging), enc(s.right.level), b(s.right.charging),
            enc(s.case.level), b(s.case.charging), time,
        ).joinToString("|")
        context.getSharedPreferences("podpil", Context.MODE_PRIVATE).edit().putString(KEY, v).apply()
    }

    fun load(context: Context): Pair<PodsStatus, Long>? = try {
        val raw = context.getSharedPreferences("podpil", Context.MODE_PRIVATE).getString(KEY, null)
        raw?.split("|")?.takeIf { it.size == 8 }?.let { p ->
            val status = PodsStatus(
                model = PodModels.find(p[0].toInt()),
                left = Pod(dec(p[1]), p[2] == "1", false),
                right = Pod(dec(p[3]), p[4] == "1", false),
                case = Pod(dec(p[5]), p[6] == "1", false),
                rssi = 0,
            )
            status to p[7].toLong()
        }
    } catch (_: Exception) {
        null
    }

    private fun enc(v: Int?) = v ?: -1
    private fun dec(v: String) = v.toInt().takeIf { it >= 0 }
    private fun b(v: Boolean) = if (v) 1 else 0
}
