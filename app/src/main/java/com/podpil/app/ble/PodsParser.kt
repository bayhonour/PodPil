package com.podpil.app.ble

/**
 * Apple "Proximity Pairing" (tip 0x07) BLE reklam paketini çözer.
 *
 * Android, üretici verisini Apple şirket kimliği (0x004C) çıkarılmış olarak verir:
 *  [0]  0x07  mesaj tipi
 *  [1]  uzunluk (genelde 0x19)
 *  [2]  önek
 *  [3-4] model kimliği (little-endian, ör. 0x2014 = AirPods Pro 2)
 *  [5]  durum bayrakları (hangi tekli birincil, kulakta mı …)
 *  [6]  iki tekli pil (yüksek / düşük nibble, 0-10 → %0-100, 15 = yok)
 *  [7]  yüksek nibble: şarj bayrakları, düşük nibble: kutu pili
 */
object PodsParser {

    private const val UNKNOWN = 0x0F

    /** Apple verisi TLV dizisidir: [tip][uzunluk][veri]… — içinden tipleri çıkarır. */
    fun types(data: ByteArray): List<Int> {
        val out = mutableListOf<Int>()
        var i = 0
        while (i + 1 < data.size) {
            out += data[i].u()
            val len = data[i + 1].u()
            i += 2 + len
        }
        return out
    }

    /** 0x07 kaydını dizinin neresinde olursa olsun bulur. */
    fun findProximity(data: ByteArray): ByteArray? {
        var i = 0
        while (i + 1 < data.size) {
            val type = data[i].u()
            val len = data[i + 1].u()
            if (type == 0x07) return data.copyOfRange(i, minOf(data.size, i + 2 + len))
            i += 2 + len
        }
        return null
    }

    fun parse(raw: ByteArray, rssi: Int): PodsStatus? {
        val data = findProximity(raw) ?: return null
        if (data.size < 8) return null

        val modelId = (data[4].u() shl 8) or data[3].u()
        val status = data[5].u()
        val pods = data[6].u()
        val flagsCase = data[7].u()

        // Bit 5 ayarlıysa yayını yapan (birincil) tekli soldur.
        val leftPrimary = (status and 0x20) != 0

        val low = pods and 0x0F
        val high = (pods shr 4) and 0x0F
        val leftRaw = if (leftPrimary) low else high
        val rightRaw = if (leftPrimary) high else low
        val caseRaw = flagsCase and 0x0F

        val charge = (flagsCase shr 4) and 0x0F
        val leftCharging = charge and (if (leftPrimary) 0b001 else 0b010) != 0
        val rightCharging = charge and (if (leftPrimary) 0b010 else 0b001) != 0
        val caseCharging = charge and 0b100 != 0

        // Kulak algılama: bit 1 birincil, bit 3 ikincil tekli.
        val primaryInEar = status and 0x02 != 0
        val secondaryInEar = status and 0x08 != 0
        val leftInEar = if (leftPrimary) primaryInEar else secondaryInEar
        val rightInEar = if (leftPrimary) secondaryInEar else primaryInEar

        val model = PodModels.find(modelId)

        val left = Pod(level(leftRaw), leftCharging && level(leftRaw) != null, leftInEar && !leftCharging)
        val right = Pod(level(rightRaw), rightCharging && level(rightRaw) != null, rightInEar && !rightCharging)
        val case = Pod(level(caseRaw), caseCharging && level(caseRaw) != null, false)

        if (left.level == null && right.level == null && case.level == null) return null
        return PodsStatus(model, left, right, case, rssi)
    }

    private fun level(raw: Int): Int? = when {
        raw == UNKNOWN -> null
        raw >= 10 -> 100
        else -> raw * 10
    }

    private fun Byte.u(): Int = toInt() and 0xFF

    fun hex(data: ByteArray, max: Int = 14): String =
        data.take(max).joinToString(" ") { "%02X".format(it.toInt() and 0xFF) } + if (data.size > max) " …" else ""
}

data class Pod(
    val level: Int?,
    val charging: Boolean,
    val inEar: Boolean,
)

data class PodsStatus(
    val model: PodModel,
    val left: Pod,
    val right: Pod,
    val case: Pod,
    val rssi: Int,
) {
    /** Tek parça kulaklıklar (AirPods Max vb.) için tek pil değeri. */
    val single: Pod get() = if (left.level != null) left else right

    val signalBars: Int
        get() = when {
            rssi >= -50 -> 4
            rssi >= -62 -> 3
            rssi >= -74 -> 2
            else -> 1
        }
}

enum class PodKind { BUDS, BUDS_PRO, OVER_EAR }

data class PodModel(val id: Int, val name: String, val kind: PodKind)

object PodModels {
    private val known = listOf(
        PodModel(0x2002, "AirPods", PodKind.BUDS),
        PodModel(0x200F, "AirPods 2", PodKind.BUDS),
        PodModel(0x2013, "AirPods 3", PodKind.BUDS),
        PodModel(0x2019, "AirPods 4", PodKind.BUDS),
        PodModel(0x201B, "AirPods 4 ANC", PodKind.BUDS),
        PodModel(0x200E, "AirPods Pro", PodKind.BUDS_PRO),
        PodModel(0x2014, "AirPods Pro 2", PodKind.BUDS_PRO),
        PodModel(0x2024, "AirPods Pro 2 USB‑C", PodKind.BUDS_PRO),
        PodModel(0x2027, "AirPods Pro 3", PodKind.BUDS_PRO),
        PodModel(0x200A, "AirPods Max", PodKind.OVER_EAR),
        PodModel(0x201F, "AirPods Max USB‑C", PodKind.OVER_EAR),
        PodModel(0x200B, "Powerbeats Pro", PodKind.BUDS_PRO),
        PodModel(0x2012, "Beats Fit Pro", PodKind.BUDS_PRO),
        PodModel(0x2011, "Beats Studio Buds", PodKind.BUDS_PRO),
        PodModel(0x2016, "Beats Studio Buds+", PodKind.BUDS_PRO),
        PodModel(0x2006, "Beats Solo3", PodKind.OVER_EAR),
        PodModel(0x2009, "Beats Studio3", PodKind.OVER_EAR),
        PodModel(0x200C, "Beats Solo Pro", PodKind.OVER_EAR),
        PodModel(0x2017, "Beats Studio Pro", PodKind.OVER_EAR),
    ).associateBy { it.id }

    fun find(id: Int): PodModel = known[id] ?: PodModel(id, "AirPods", PodKind.BUDS_PRO)
}
