package com.reaprojects.poc.data

/**
 * MT de interfaz del original (objeto global `0x5aed28` en Yugi_Pc.exe; Kaiba
 * 533640/5334e0, Joey 55c140/55c0e0 son la misma rutina). NO es el rand() del
 * CRT del núcleo del duelo: lo comparten janken, bustos, reacciones, mazo del
 * rival, premios, efectos y tutorial (21 llamadores en Yugi).
 *
 * Port de `ui_random.gd` del reference: init de Knuth con el LCG 69069, genrand
 * clásico (tabla {0, 0x9908b0df}) e instancia compartida sembrada una sola vez
 * con el reloj (0x40c140 siembra con GetTickCount).
 */
class UiRandom(seed: Int = -1) {
    private val mt = IntArray(624)
    private var index = UNSEEDED

    init {
        if (seed >= 0) reseed(seed)
    }

    /** 530fe0: inicialización antigua de Knuth con el LCG 69069 (0x10dcd). */
    fun reseed(seed: Int) {
        var value = seed
        for (i in 0 until 624) {
            val upper = value and 0xffff0000.toInt()
            value = value * 69069 + 1
            mt[i] = upper or (value ushr 16)
            value = value * 69069 + 1
        }
        index = 624
    }

    /** 531140: genrand clásico. Devuelve 32 bits (comparar como unsigned). */
    fun next(): Int {
        if (index >= 624) {
            if (index == UNSEEDED) reseed(0x1105)
            for (i in 0 until 624) {
                val y = (mt[i] and 0x80000000.toInt()) or (mt[(i + 1) % 624] and 0x7fffffff)
                mt[i] = mt[(i + 397) % 624] xor (y ushr 1) xor (if (y and 1 != 0) 0x9908b0df.toInt() else 0)
            }
            index = 0
        }
        var value = mt[index]
        index += 1
        value = value xor (value ushr 11)
        value = value xor ((value and 0xff3a58ad.toInt()) shl 7)
        value = value xor ((value and 0xffffdf8c.toInt()) shl 15)
        return value xor (value ushr 18)
    }

    companion object {
        /** 531140: índice 0x271 = sin sembrar (al pedir un número se siembra con 0x1105). */
        const val UNSEEDED = 0x271

        private var shared: UiRandom? = null

        /** Semilla de la instancia compartida y números sacados desde entonces (diagnóstico). */
        var sharedSeed: Int = -1
            private set
        var sharedDraws: Int = 0
            private set

        /** GetTickCount de 40c140: hora del sistema en ms. */
        fun clockSeed(): Int = (System.currentTimeMillis() and 0xffffffffL).toInt()

        fun seedShared(seed: Int) {
            val instance = shared ?: UiRandom().also { shared = it }
            instance.reseed(seed)
            sharedSeed = seed
            sharedDraws = 0
        }

        /** FUN_00531140 sobre el objeto global 0x5aed28. Devuelve 32 bits unsigned como Long. */
        fun draw(): Long {
            if (shared == null) seedShared(clockSeed())
            sharedDraws += 1
            return shared!!.next().toLong() and 0xffffffffL
        }

        /** FUN_00401ba0: 0 sin llamar al MT si n == 0; si no, MT % n. */
        fun drawMod(n: Int): Int = if (n == 0) 0 else (draw() % n).toInt()
    }
}
