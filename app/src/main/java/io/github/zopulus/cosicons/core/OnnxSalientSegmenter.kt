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
        private val NORM_R_LUT = FloatArray(256) { i -> ((i / 255.0f) - 0.485f) / 0.229f }
        private val NORM_G_LUT = FloatArray(256) { i -> ((i / 255.0f) - 0.456f) / 0.224f }
        private val NORM_B_LUT = FloatArray(256) { i -> ((i / 255.0f) - 0.406f) / 0.225f }
    }

    // Lazy-allocated on first actual on-device inference (saves heap on cold launch)
    private val scratchPixels by lazy(LazyThreadSafetyMode.NONE) { IntArray(PLANE_SIZE) }
    private val scratchPlanar by lazy(LazyThreadSafetyMode.NONE) { FloatArray(3 * PLANE_SIZE) }
    private val scratchFloatBuf by lazy(LazyThreadSafetyMode.NONE) { ByteBuffer.allocateDirect(3 * PLANE_SIZE * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer() }
    private val scratchRawMap by lazy(LazyThreadSafetyMode.NONE) { FloatArray(PLANE_SIZE) }

    @Synchronized
    private fun ensureSession(): OrtSession {
        session?.let { return it }
        val ortEnv = OrtEnvironment.getEnvironment()
        val currentModelName = "u2netp_v4_r591_atomic.onnx"
        val modelFile = java.io.File(appContext.filesDir, currentModelName)
        // Clean up any stale u2netp*.onnx or crashed u2netp-*.tmp files
        appContext.filesDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name != currentModelName && (
                    (f.name.startsWith("u2netp") && f.name.endsWith(".onnx")) ||
                        (f.name.startsWith("u2netp-") && f.name.endsWith(".tmp"))
                    )
            ) {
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

        val swSrc = SafeBitmaps.ensureSoftwareArgb(src, recycleInputIfConverted = false)
        val scaled = if (swSrc.width == MODEL_SIZE && swSrc.height == MODEL_SIZE) {
            swSrc
        } else {
            Bitmap.createScaledBitmap(swSrc, MODEL_SIZE, MODEL_SIZE, true)
        }

        val pixels = scratchPixels
        try {
            scaled.getPixels(pixels, 0, MODEL_SIZE, 0, 0, MODEL_SIZE, MODEL_SIZE)
        } finally {
            if (scaled !== swSrc && scaled !== src) scaled.recycle()
            if (swSrc !== src) swSrc.recycle()
        }

        val planar = scratchPlanar
        val gOff = PLANE_SIZE
        val bOff = 2 * PLANE_SIZE
        // ImageNet normalization: mean=[0.485, 0.456, 0.406], std=[0.229, 0.224, 0.225]
        for (i in 0 until PLANE_SIZE) {
            val c = pixels[i]
            planar[i] = NORM_R_LUT[(c ushr 16) and 0xFF]
            planar[gOff + i] = NORM_G_LUT[(c ushr 8) and 0xFF]
            planar[bOff + i] = NORM_B_LUT[c and 0xFF]
        }
        val floatBuf = scratchFloatBuf
        floatBuf.rewind()
        floatBuf.put(planar)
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
        val invSpan = 1f / max(1e-5f, maxV - minV)
        for (i in rawMap.indices) {
            rawMap[i] = ((rawMap[i] - minV) * invSpan).coerceIn(0f, 1f)
        }

        // Bilinear upsample from 320x320 -> targetSize x targetSize
        if (targetSize == MODEL_SIZE) return rawMap.copyOf()
        val out = FloatArray(targetSize * targetSize)
        val scale = (MODEL_SIZE - 1).toFloat() / max(1, targetSize - 1).toFloat()
        val x0Arr = IntArray(targetSize)
        val x1Arr = IntArray(targetSize)
        val wxArr = FloatArray(targetSize)
        for (x in 0 until targetSize) {
            val sx = x * scale
            val x0 = sx.toInt().coerceIn(0, MODEL_SIZE - 1)
            x0Arr[x] = x0
            x1Arr[x] = min(MODEL_SIZE - 1, x0 + 1)
            wxArr[x] = sx - x0
        }
        for (y in 0 until targetSize) {
            val sy = y * scale
            val y0 = sy.toInt().coerceIn(0, MODEL_SIZE - 1)
            val y1 = min(MODEL_SIZE - 1, y0 + 1)
            val wy = sy - y0
            val oneMinusWy = 1f - wy
            val row0 = y0 * MODEL_SIZE
            val row1 = y1 * MODEL_SIZE
            val dstRow = y * targetSize
            for (x in 0 until targetSize) {
                val x0 = x0Arr[x]
                val x1 = x1Arr[x]
                val wx = wxArr[x]
                val oneMinusWx = 1f - wx
                val top = rawMap[row0 + x0] * oneMinusWx + rawMap[row0 + x1] * wx
                val bot = rawMap[row1 + x0] * oneMinusWx + rawMap[row1 + x1] * wx
                out[dstRow + x] = top * oneMinusWy + bot * wy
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
