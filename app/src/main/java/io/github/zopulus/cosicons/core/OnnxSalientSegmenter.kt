package io.github.zopulus.cosicons.core

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/**
 * On-device U2-Netp Salient Object Segmentation powered by ONNX Runtime Android.
 * Runs offline using the default CPU execution provider.
 */
class OnnxSalientSegmenter(context: Context) {

    private val appContext = context.applicationContext
    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var inputName: String = "input.1"
    private var outputName: String = "1959"

    private companion object {
        private const val MODEL_SIZE = 320
        private const val PLANE_SIZE = MODEL_SIZE * MODEL_SIZE
        private val INPUT_SHAPE = longArrayOf(1L, 3L, MODEL_SIZE.toLong(), MODEL_SIZE.toLong())
    }

    // Lazy-allocated on first actual on-device inference (saves ~2.05 MB heap on cold launch)
    private val scratchPixels by lazy(LazyThreadSafetyMode.NONE) { IntArray(PLANE_SIZE) }
    private val scratchFloatBuf by lazy(LazyThreadSafetyMode.NONE) { ByteBuffer.allocateDirect(3 * PLANE_SIZE * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer() }
    private val scratchRawMap by lazy(LazyThreadSafetyMode.NONE) { FloatArray(PLANE_SIZE) }

    @Synchronized
    private fun ensureSession(): OrtSession {
        session?.let { return it }
        val ortEnv = OrtEnvironment.getEnvironment()
        val currentModelName = "u2netp_v4_r591_atomic.onnx"
        val modelFile = java.io.File(appContext.filesDir, currentModelName)
        // Clean up any stale u2netp*.onnx from older versions so model upgrades take effect immediately
        appContext.filesDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.startsWith("u2netp") && f.name.endsWith(".onnx") && f.name != currentModelName) {
                runCatching { f.delete() }
            }
        }
        if (!modelFile.isFile || modelFile.length() < 4_000_000L) {
            val temporary = java.io.File.createTempFile("u2netp-", ".tmp", modelFile.parentFile)
            try {
                appContext.assets.open("u2netp.onnx").use { input ->
                    temporary.outputStream().use { output -> input.copyTo(output) }
                }
                android.system.Os.rename(temporary.absolutePath, modelFile.absolutePath)
            } finally {
                temporary.delete()
            }
        }
        // Do NOT enable XNNPACK EP here: onnxruntime 1.20's XNNPACK cpuinfo aborts (SIGABRT)
        // on Snapdragon 8 Elite / Oryon custom ARMv9 cores. Standard ARM64 NEON runs in ~15ms.
        val ortSession = OrtSession.SessionOptions().use { opts ->
            opts.setIntraOpNumThreads(4)
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            ortEnv.createSession(modelFile.absolutePath, opts)
        }
        inputName = ortSession.inputNames.first()
        outputName = ortSession.outputNames.first()
        env = ortEnv
        session = ortSession
        return ortSession
    }

    /**
     * Predicts foreground saliency map in [0f..1f] upsampled to [targetSize x targetSize].
     */
    @Synchronized
    fun predictSaliency(src: Bitmap, targetSize: Int = 432): FloatArray {
        val sess = ensureSession()
        val ortEnv = env ?: OrtEnvironment.getEnvironment()

        val scaled = if (src.width == MODEL_SIZE && src.height == MODEL_SIZE) {
            src
        } else {
            Bitmap.createScaledBitmap(src, MODEL_SIZE, MODEL_SIZE, true)
        }

        val pixels = scratchPixels
        try {
            scaled.getPixels(pixels, 0, MODEL_SIZE, 0, 0, MODEL_SIZE, MODEL_SIZE)
        } finally {
            if (scaled !== src) scaled.recycle()
        }

        val floatBuf = scratchFloatBuf
        // ImageNet normalization: mean=[0.485, 0.456, 0.406], std=[0.229, 0.224, 0.225]
        for (i in 0 until PLANE_SIZE) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF) / 255.0f
            val g = ((c shr 8) and 0xFF) / 255.0f
            val b = (c and 0xFF) / 255.0f
            floatBuf.put(i, (r - 0.485f) / 0.229f)
            floatBuf.put(PLANE_SIZE + i, (g - 0.456f) / 0.224f)
            floatBuf.put(2 * PLANE_SIZE + i, (b - 0.406f) / 0.225f)
        }
        floatBuf.rewind()

        val rawMap = scratchRawMap
        OnnxTensor.createTensor(ortEnv, floatBuf, INPUT_SHAPE).use { inputTensor ->
            sess.run(mapOf(inputName to inputTensor), setOf(outputName)).use { result ->
                val outTensor = result.get(0) as OnnxTensor
                val outBuf = outTensor.floatBuffer
                outBuf.rewind()
                outBuf.get(rawMap)
            }
        }

        var minV = Float.MAX_VALUE
        var maxV = -Float.MAX_VALUE
        for (v in rawMap) {
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        val span = max(1e-5f, maxV - minV)
        for (i in rawMap.indices) {
            rawMap[i] = ((rawMap[i] - minV) / span).coerceIn(0f, 1f)
        }

        // Bilinear upsample from 320x320 -> targetSize x targetSize
        if (targetSize == MODEL_SIZE) return rawMap.copyOf()
        val out = FloatArray(targetSize * targetSize)
        val scale = (MODEL_SIZE - 1).toFloat() / max(1, targetSize - 1).toFloat()
        for (y in 0 until targetSize) {
            val sy = y * scale
            val y0 = sy.toInt().coerceIn(0, MODEL_SIZE - 1)
            val y1 = min(MODEL_SIZE - 1, y0 + 1)
            val wy = sy - y0
            for (x in 0 until targetSize) {
                val sx = x * scale
                val x0 = sx.toInt().coerceIn(0, MODEL_SIZE - 1)
                val x1 = min(MODEL_SIZE - 1, x0 + 1)
                val wx = sx - x0
                val v00 = rawMap[y0 * MODEL_SIZE + x0]
                val v01 = rawMap[y0 * MODEL_SIZE + x1]
                val v10 = rawMap[y1 * MODEL_SIZE + x0]
                val v11 = rawMap[y1 * MODEL_SIZE + x1]
                val top = v00 * (1f - wx) + v01 * wx
                val bot = v10 * (1f - wx) + v11 * wx
                out[y * targetSize + x] = top * (1f - wy) + bot * wy
            }
        }
        return out
    }

    @Synchronized
    fun close() {
        runCatching { session?.close() }
        session = null
    }
}
