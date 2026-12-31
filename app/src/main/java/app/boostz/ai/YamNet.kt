package app.boostz.ai

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * YAMNet (Google, licence Apache 2.0) : réseau de neurones entraîné sur AudioSet, qui reconnaît
 * 521 types de sons. Exécuté entièrement sur le téléphone, en Kotlin pur : aucune bibliothèque
 * native, aucune donnée envoyée. Les poids viennent de assets/yamnet.bin (tools/export_yamnet.py).
 *
 * Calcul en entiers 8 bits, identique au modèle TensorFlow Lite d'origine.
 */
class YamNet(bytes: ByteArray) {
    val labels: List<String>

    private val window: FloatArray
    private val melBias: Float
    private val melStart = IntArray(MEL)
    private val melRows: Array<FloatArray>
    private val inScale: Float
    private val inZero: Int
    private val layers: List<Conv>
    private val pool: Quant
    private val dense: Quant
    private val denseBias: IntArray
    private val denseWeights: ByteArray
    private val sigmoid: FloatArray

    private val fft = Fft(FFT)

    private class Quant(val inZero: Int, val outZero: Int, val factor: Double)

    private class Conv(
        val depthwise: Boolean, val kernel: Int, val stride: Int, val inC: Int, val outC: Int,
        val h: Int, val w: Int, val inZero: Int, val outZero: Int,
        val factor: DoubleArray, val bias: IntArray, val weights: ByteArray
    )

    init {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(b.getInt() == 0x314D4159 && b.getInt() == 1) { "yamnet.bin" }
        labels = List(b.getInt()) { ByteArray(b.getShort().toInt()).also { b.get(it) }.decodeToString() }
        window = floats(b, WINDOW)
        melBias = b.getFloat()
        melRows = Array(MEL) { i ->
            melStart[i] = b.getShort().toInt()
            floats(b, b.getShort().toInt())
        }
        inScale = b.getFloat()
        inZero = b.getInt()
        layers = List(b.getInt()) { readConv(b) }
        pool = readQuant(b, 1f)
        val sIn = b.getFloat(); val zIn = b.getInt()
        val sOut = b.getFloat(); val zOut = b.getInt()
        val sW = b.getFloat(); val n = b.getInt()
        dense = Quant(zIn, zOut, sIn.toDouble() * sW / sOut)
        denseBias = IntArray(labels.size) { b.getInt() }
        denseWeights = ByteArray(labels.size * n).also { b.get(it) }
        foldZero(denseBias, denseWeights, n, zIn)
        val outScale = b.getFloat()
        val outZero = b.getInt()
        sigmoid = FloatArray(256) { i ->
            val y = 1.0 / (1.0 + exp(-(i - 128 - zOut) * sOut.toDouble()))
            (clamp(y / outScale, outZero) - outZero) * outScale
        }
    }

    /** [wave] : [INPUT] échantillons mono à 16 kHz (-1..1). Renvoie un score 0..1 par étiquette. */
    fun classify(wave: FloatArray): FloatArray {
        require(wave.size == INPUT)
        var x = features(wave)
        for (l in layers) x = if (l.depthwise) depthwise(l, x) else if (l.kernel == 1) pointwise(l, x) else full(l, x)
        // Moyenne sur le temps et la fréquence, puis couche finale.
        val c = layers.last().outC
        val cells = x.size / c
        val mean = ByteArray(c) { k ->
            var acc = 0
            for (p in 0 until cells) acc += x[p * c + k] - pool.inZero
            clamp(acc.toDouble() / cells * pool.factor, pool.outZero).toByte()
        }
        return FloatArray(labels.size) { i ->
            val acc = denseBias[i] + dot(mean, 0, denseWeights, i * c, c)
            sigmoid[clamp(acc * dense.factor, dense.outZero) + 128]
        }
    }

    /** Spectrogramme log-mel 96 x 64, quantifié comme l'attend le réseau. */
    private fun features(wave: FloatArray): ByteArray {
        val out = ByteArray(FRAMES * MEL)
        val re = FloatArray(FFT)
        val im = FloatArray(FFT)
        val mag = FloatArray(FFT / 2 + 1)
        for (f in 0 until FRAMES) {
            re.fill(0f); im.fill(0f)
            for (i in 0 until WINDOW) re[i] = wave[f * HOP + i] * window[i]
            fft.run(re, im)
            for (k in mag.indices) mag[k] = sqrt(re[k] * re[k] + im[k] * im[k])
            for (m in 0 until MEL) {
                var e = melBias
                val row = melRows[m]
                for (k in row.indices) e += row[k] * mag[melStart[m] + k]
                out[f * MEL + m] = clamp(ln(e).toDouble() / inScale, inZero).toByte()
            }
        }
        return out
    }

    private fun pointwise(l: Conv, x: ByteArray): ByteArray {
        val cells = l.h * l.w
        val out = ByteArray(cells * l.outC)
        for (p in 0 until cells) for (o in 0 until l.outC) {
            val acc = l.bias[o] + dot(x, p * l.inC, l.weights, o * l.inC, l.inC)
            out[p * l.outC + o] = clamp(acc * l.factor[o], l.outZero).toByte()
        }
        return out
    }

    private inline fun slide(l: Conv, cell: (outCell: Int, dy: Int, dx: Int, inCell: Int) -> Unit, done: (Int) -> Unit) {
        val oh = (l.h + l.stride - 1) / l.stride
        val ow = (l.w + l.stride - 1) / l.stride
        val top = maxOf((oh - 1) * l.stride + l.kernel - l.h, 0) / 2
        val left = maxOf((ow - 1) * l.stride + l.kernel - l.w, 0) / 2
        for (oy in 0 until oh) for (ox in 0 until ow) {
            for (dy in 0 until l.kernel) for (dx in 0 until l.kernel) {
                val y = oy * l.stride + dy - top
                val xx = ox * l.stride + dx - left
                // Hors image : -1 (la valeur « zéro » du signal).
                cell(oy * ow + ox, dy, dx, if (y in 0 until l.h && xx in 0 until l.w) y * l.w + xx else -1)
            }
            done(oy * ow + ox)
        }
    }

    private fun outputCells(l: Conv) = ((l.h + l.stride - 1) / l.stride) * ((l.w + l.stride - 1) / l.stride)

    private fun depthwise(l: Conv, x: ByteArray): ByteArray {
        val c = l.outC
        val out = ByteArray(outputCells(l) * c)
        val acc = l.bias.copyOf()
        slide(l, { _, dy, dx, inCell ->
            val wo = (dy * l.kernel + dx) * c
            if (inCell >= 0) {
                val xo = inCell * c
                for (k in 0 until c) acc[k] += x[xo + k] * l.weights[wo + k]
            } else {
                for (k in 0 until c) acc[k] += l.inZero * l.weights[wo + k]
            }
        }) { cell ->
            for (k in 0 until c) out[cell * c + k] = clamp(acc[k] * l.factor[k], l.outZero).toByte()
            l.bias.copyInto(acc)
        }
        return out
    }

    /** Première couche : une seule voie en entrée. */
    private fun full(l: Conv, x: ByteArray): ByteArray {
        val c = l.outC
        val area = l.kernel * l.kernel
        val out = ByteArray(outputCells(l) * c)
        val acc = l.bias.copyOf()
        slide(l, { _, dy, dx, inCell ->
            val v = if (inCell >= 0) x[inCell].toInt() else l.inZero
            for (k in 0 until c) acc[k] += v * l.weights[k * area + dy * l.kernel + dx]
        }) { cell ->
            for (k in 0 until c) out[cell * c + k] = clamp(acc[k] * l.factor[k], l.outZero).toByte()
            l.bias.copyInto(acc)
        }
        return out
    }

    private fun readConv(b: ByteBuffer): Conv {
        val depthwise = b.get().toInt() == 1
        val kernel = b.get().toInt()
        val stride = b.get().toInt()
        val inC = b.getShort().toInt(); val outC = b.getShort().toInt()
        val h = b.getShort().toInt(); val w = b.getShort().toInt()
        val sIn = b.getFloat(); val zIn = b.getInt()
        val sOut = b.getFloat(); val zOut = b.getInt()
        val scales = floats(b, outC)
        val bias = IntArray(outC) { b.getInt() }
        val area = kernel * kernel
        val weights = ByteArray(outC * area * (if (depthwise) 1 else inC)).also { b.get(it) }
        if (depthwise) {
            for (k in weights.indices) bias[k % outC] -= zIn * weights[k]
        } else {
            require(kernel == 1 || inC == 1)
            foldZero(bias, weights, area * inC, zIn)
        }
        val factor = DoubleArray(outC) { sIn.toDouble() * scales[it] / sOut }
        return Conv(depthwise, kernel, stride, inC, outC, h, w, zIn, zOut, factor, bias, weights)
    }

    private fun readQuant(b: ByteBuffer, weightScale: Float): Quant {
        val sIn = b.getFloat(); val zIn = b.getInt()
        val sOut = b.getFloat(); val zOut = b.getInt()
        return Quant(zIn, zOut, sIn.toDouble() * weightScale / sOut)
    }

    /** Intègre le décalage du zéro d'entrée dans le biais : la boucle principale n'a plus à le retirer. */
    private fun foldZero(bias: IntArray, weights: ByteArray, n: Int, zero: Int) {
        for (o in bias.indices) {
            var sum = 0
            for (k in 0 until n) sum += weights[o * n + k]
            bias[o] -= zero * sum
        }
    }

    private fun dot(a: ByteArray, ao: Int, b: ByteArray, bo: Int, n: Int): Int {
        var acc = 0
        for (i in 0 until n) acc += a[ao + i] * b[bo + i]
        return acc
    }

    private fun clamp(v: Double, zero: Int): Int = (floor(v + 0.5).toInt() + zero).coerceIn(-128, 127)

    private fun floats(b: ByteBuffer, n: Int) = FloatArray(n) { b.getFloat() }

    companion object {
        /** 0,975 seconde à 16 kHz. */
        const val INPUT = 15600
        const val RATE = 16000
        private const val FRAMES = 96
        private const val MEL = 64
        private const val WINDOW = 400
        private const val HOP = 160
        private const val FFT = 512
    }
}

/** Transformée de Fourier rapide sur place ([n] puissance de deux). */
internal class Fft(private val n: Int) {
    private val cosT = FloatArray(n / 2) { cos(2 * PI * it / n).toFloat() }
    private val sinT = FloatArray(n / 2) { sin(2 * PI * it / n).toFloat() }

    fun run(re: FloatArray, im: FloatArray) {
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val r = re[i]; re[i] = re[j]; re[j] = r
                val m = im[i]; im[i] = im[j]; im[j] = m
            }
        }
        var len = 2
        while (len <= n) {
            val half = len / 2
            val step = n / len
            for (start in 0 until n step len) for (k in 0 until half) {
                val c = cosT[k * step]; val s = -sinT[k * step]
                val a = start + k; val b = a + half
                val r = re[b] * c - im[b] * s
                val m = re[b] * s + im[b] * c
                re[b] = re[a] - r; im[b] = im[a] - m
                re[a] += r; im[a] += m
            }
            len *= 2
        }
    }
}
