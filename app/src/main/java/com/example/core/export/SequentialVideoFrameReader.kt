package com.example.core.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri

/**
 * Forward-only sequential video frame reader backed by MediaCodec (YUV420Flexible -> ARGB).
 *
 * Avoids the severe overhead of calling [MediaMetadataRetriever.getFrameAtTime] with
 * OPTION_CLOSEST on every single frame (which re-seeks and re-decodes from the previous keyframe
 * for every frame). Falls back cleanly to MediaMetadataRetriever if the source codec rejects
 * byte-buffer decoding.
 */
internal class SequentialVideoFrameReader(
    private val context: Context,
    private val uriString: String
) {
    private var extractor: MediaExtractor? = null
    private var videoFormat: MediaFormat? = null
    private var videoMime: String? = null
    private var decoder: MediaCodec? = null
    private var activeDecoderName: String? = null
    private val decoderState = PipelineCodecState(PipelineRole.VIDEO_DECODER)
    private var decoderCandidates: List<CodecCandidate> = emptyList()
    private var fallbackRetriever: MediaMetadataRetriever? = null
    private var useFallbackOnly = false
    private var initialized = false

    private var bufInfo = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    private var currentPtsUs = Long.MIN_VALUE
    private var rotationDeg = 0

    private var argbScratch = IntArray(0)
    private var rawBitmap: Bitmap? = null
    private var rotatedBitmap: Bitmap? = null
    private var rotatedCanvas: Canvas? = null
    private val rotMatrix = Matrix()
    private var hasDecodedFrame = false

    private var lastFallbackBucketUs = Long.MIN_VALUE
    private var lastFallbackBmp: Bitmap? = null

    fun getFrameAt(targetUs: Long): Bitmap? {
        val safeTargetUs = targetUs.coerceAtLeast(0L)
        if (!initialized) initDecoder()
        if (useFallbackOnly) return getFallbackFrame(safeTargetUs)

        // Reuse current frame if target is effectively identical
        if (hasDecodedFrame && currentPtsUs != Long.MIN_VALUE &&
            kotlin.math.abs(safeTargetUs - currentPtsUs) <= 12_000L
        ) {
            return activeBitmap()
        }

        // If caller seeks backward (reverse/time-remap) or jumps far ahead (> 3s), seek extractor cleanly
        if (currentPtsUs != Long.MIN_VALUE &&
            (safeTargetUs + 30_000L < currentPtsUs || safeTargetUs - currentPtsUs > 3_000_000L)
        ) {
            seekTo(safeTargetUs)
        }

        return decodeForwardTo(safeTargetUs) ?: run {
            if (hasDecodedFrame) activeBitmap() else getFallbackFrame(safeTargetUs)
        }
    }

    private fun initDecoder() {
        initialized = true
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: run {
            useFallbackOnly = true
            return
        }
        val ext = MediaExtractor()
        try {
            ext.setDataSource(context, uri, null)
            val vTrack = (0 until ext.trackCount).firstOrNull { i ->
                ext.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: run {
                runCatching { ext.release() }
                useFallbackOnly = true
                return
            }
            val fmt = ext.getTrackFormat(vTrack)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: run {
                runCatching { ext.release() }
                useFallbackOnly = true
                return
            }
            rotationDeg = if (fmt.containsKey(MediaFormat.KEY_ROTATION)) {
                ((fmt.getInteger(MediaFormat.KEY_ROTATION) % 360) + 360) % 360
            } else 0
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            ext.selectTrack(vTrack)

            videoFormat = fmt
            videoMime = mime
            decoderCandidates = HybridCodecSelector.discoverCandidates(mime, PipelineRole.VIDEO_DECODER)

            val selected = HybridCodecSelector.createAndConfigureDecoder(
                mime = mime,
                format = fmt,
                surface = null,
                state = decoderState,
                allCandidates = decoderCandidates
            )
            selected.codec.start()
            extractor = ext
            decoder = selected.codec
            activeDecoderName = selected.candidate.name
        } catch (_: Exception) {
            runCatching { ext.release() }
            runCatching { decoder?.release() }
            extractor = null
            decoder = null
            activeDecoderName = null
            useFallbackOnly = true
        }
    }

    private fun fallbackVideoDecoderAt(resumePtsUs: Long, reason: String): Boolean {
        val ext = extractor ?: return false
        val fmt = videoFormat ?: return false
        val mime = videoMime ?: return false

        activeDecoderName?.let { failed ->
            decoderState.markCandidateFailed(failed, reason, isRuntimeFailure = true)
        }
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        decoder = null
        activeDecoderName = null

        return try {
            val selected = HybridCodecSelector.createAndConfigureDecoder(
                mime = mime,
                format = fmt,
                surface = null,
                state = decoderState,
                allCandidates = decoderCandidates
            )
            val safeSeekUs = resumePtsUs.coerceAtLeast(0L)
            ext.seekTo(safeSeekUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            selected.codec.start()
            decoder = selected.codec
            activeDecoderName = selected.candidate.name
            inputDone = false
            outputDone = false
            true
        } catch (_: Exception) {
            useFallbackOnly = true
            false
        }
    }

    private fun seekTo(targetUs: Long) {
        val ext = extractor ?: return
        val dec = decoder ?: return
        runCatching {
            ext.seekTo(targetUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            dec.flush()
            inputDone = false
            outputDone = false
            currentPtsUs = Long.MIN_VALUE
        }.onFailure {
            useFallbackOnly = true
        }
    }

    private fun decodeForwardTo(targetUs: Long): Bitmap? {
        val ext = extractor ?: return null
        var nonOutputLoops = 0
        var eosWaitLoops = 0

        while (!outputDone && !useFallbackOnly && nonOutputLoops < 800) {
            val dec = decoder ?: return null
            try {
                // Keep decoder input queue fed
                while (!inputDone) {
                    val inIdx = dec.dequeueInputBuffer(0L)
                    if (inIdx < 0) break
                    val inBuf = dec.getInputBuffer(inIdx) ?: break
                    val size = ext.readSampleData(inBuf, 0)
                    if (size < 0) {
                        dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        dec.queueInputBuffer(inIdx, 0, size, ext.sampleTime, 0)
                        ext.advance()
                    }
                }

                val outIdx = dec.dequeueOutputBuffer(bufInfo, 2_000L)
                when {
                    outIdx >= 0 -> {
                        nonOutputLoops = 0
                        eosWaitLoops = 0
                        val eos = (bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val ptsUs = bufInfo.presentationTimeUs.coerceAtLeast(0L)
                        // Suppress duplicate or older frames after runtime fallback seek.
                        if (hasDecodedFrame && ptsUs <= currentPtsUs && !eos) {
                            dec.releaseOutputBuffer(outIdx, false)
                            continue
                        }
                        val wantThisFrame = bufInfo.size > 0 && (ptsUs + 12_000L >= targetUs || eos)

                        if (wantThisFrame) {
                            val img = runCatching { dec.getOutputImage(outIdx) }.getOrNull()
                            if (img != null) {
                                convertYuvImageToBitmap(img)
                                img.close()
                                currentPtsUs = ptsUs
                                hasDecodedFrame = true
                                decoderState.commitPts(ptsUs)
                                dec.releaseOutputBuffer(outIdx, false)
                                if (eos) outputDone = true
                                return activeBitmap()
                            } else {
                                dec.releaseOutputBuffer(outIdx, false)
                                if (!fallbackVideoDecoderAt(decoderState.lastCommittedPtsOrZero(), "getOutputImage returned null")) {
                                    return getFallbackFrame(targetUs)
                                }
                                continue
                            }
                        } else {
                            // Skip intermediate frame cheaply without any YUV->RGB conversion
                            currentPtsUs = ptsUs
                            dec.releaseOutputBuffer(outIdx, false)
                            if (eos) {
                                outputDone = true
                                break
                            }
                        }
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        nonOutputLoops++
                        if (inputDone) {
                            eosWaitLoops++
                            if (eosWaitLoops > 80) {
                                outputDone = true
                                break
                            }
                        }
                    }
                    else -> {
                        nonOutputLoops++
                    }
                }
            } catch (e: Exception) {
                if (!fallbackVideoDecoderAt(decoderState.lastCommittedPtsOrZero(), e.message ?: "runtime video decode error")) {
                    return getFallbackFrame(targetUs)
                }
            }
        }
        return null
    }

    private fun convertYuvImageToBitmap(image: Image) {
        val w = image.width
        val h = image.height
        val crop = image.cropRect
        val cw = crop.width().coerceAtLeast(1)
        val ch = crop.height().coerceAtLeast(1)
        val left = crop.left
        val top = crop.top

        val totalPixels = cw * ch
        if (argbScratch.size != totalPixels) {
            argbScratch = IntArray(totalPixels)
        }
        val raw = rawBitmap
        val dst = if (raw != null && !raw.isRecycled && raw.width == cw && raw.height == ch) {
            raw
        } else {
            raw?.takeIf { !it.isRecycled }?.recycle()
            Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888).also { rawBitmap = it }
        }

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        val yLimit = yBuf.limit()
        val uLimit = uBuf.limit()
        val vLimit = vBuf.limit()

        val out = argbScratch
        var outIdx = 0
        for (j in 0 until ch) {
            val srcY = (top + j).coerceIn(0, h - 1)
            val yRowBase = srcY * yRowStride
            val uvRow = srcY ushr 1
            val uRowBase = uvRow * uRowStride
            val vRowBase = uvRow * vRowStride
            for (i in 0 until cw) {
                val srcX = (left + i).coerceIn(0, w - 1)
                val yPos = yRowBase + srcX * yPixelStride
                val uvCol = srcX ushr 1
                val uPos = uRowBase + uvCol * uPixelStride
                val vPos = vRowBase + uvCol * vPixelStride

                val yVal = if (yPos < yLimit) (yBuf.get(yPos).toInt() and 0xFF) - 16 else 0
                val uVal = if (uPos < uLimit) (uBuf.get(uPos).toInt() and 0xFF) - 128 else 0
                val vVal = if (vPos < vLimit) (vBuf.get(vPos).toInt() and 0xFF) - 128 else 0

                val y1192 = 1192 * yVal.coerceAtLeast(0)
                val r = ((y1192 + 1634 * vVal) shr 10).coerceIn(0, 255)
                val g = ((y1192 - 833 * vVal - 400 * uVal) shr 10).coerceIn(0, 255)
                val b = ((y1192 + 2066 * uVal) shr 10).coerceIn(0, 255)
                out[outIdx++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        dst.setPixels(out, 0, cw, 0, 0, cw, ch)

        if (rotationDeg != 0) {
            val swap = rotationDeg == 90 || rotationDeg == 270
            val rotW = if (swap) ch else cw
            val rotH = if (swap) cw else ch
            val existingRot = rotatedBitmap
            val targetRot = if (existingRot != null && !existingRot.isRecycled &&
                existingRot.width == rotW && existingRot.height == rotH
            ) {
                existingRot
            } else {
                existingRot?.takeIf { !it.isRecycled }?.recycle()
                Bitmap.createBitmap(rotW, rotH, Bitmap.Config.ARGB_8888).also {
                    rotatedBitmap = it
                    rotatedCanvas = Canvas(it)
                }
            }
            rotMatrix.reset()
            rotMatrix.postTranslate(-cw * 0.5f, -ch * 0.5f)
            rotMatrix.postRotate(rotationDeg.toFloat())
            rotMatrix.postTranslate(rotW * 0.5f, rotH * 0.5f)
            rotatedCanvas?.drawBitmap(dst, rotMatrix, null)
        }
    }

    private fun activeBitmap(): Bitmap? {
        return if (rotationDeg != 0) rotatedBitmap else rawBitmap
    }

    private fun getFallbackFrame(localTimeUs: Long): Bitmap? {
        val bucketUs = (localTimeUs / 33_333L) * 33_333L
        val cached = lastFallbackBmp
        if (cached != null && !cached.isRecycled && lastFallbackBucketUs == bucketUs) {
            return cached
        }
        val decoded = runCatching {
            val retriever = fallbackRetriever ?: MediaMetadataRetriever().apply {
                setDataSource(context, Uri.parse(uriString))
            }.also { fallbackRetriever = it }
            retriever.getFrameAtTime(bucketUs, MediaMetadataRetriever.OPTION_CLOSEST)
        }.getOrNull()
        if (decoded != null) {
            lastFallbackBmp?.takeIf { it !== decoded && !it.isRecycled }?.recycle()
            lastFallbackBmp = decoded
            lastFallbackBucketUs = bucketUs
            return decoded
        }
        return null
    }

    fun release() {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        decoder = null
        runCatching { extractor?.release() }
        extractor = null
        runCatching { fallbackRetriever?.release() }
        fallbackRetriever = null
        rawBitmap?.takeIf { !it.isRecycled }?.recycle()
        rawBitmap = null
        rotatedBitmap?.takeIf { !it.isRecycled }?.recycle()
        rotatedBitmap = null
        rotatedCanvas = null
        lastFallbackBmp?.takeIf { !it.isRecycled }?.recycle()
        lastFallbackBmp = null
    }
}
