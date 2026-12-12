package com.douyin.downloader.compose

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FfmpegProcessor {
    fun extractMp3320k(inputPath: String, outputPath: String, onComplete: (success: Boolean, message: String) -> Unit) {
        FFmpegKit.executeAsync("-y -i \"$inputPath\" -vn -c:a libmp3lame -b:a 320k \"$outputPath\"") { session ->
            val rc = session.returnCode
            if (ReturnCode.isSuccess(rc)) {
                onComplete(true, outputPath)
            } else {
                onComplete(false, session.failStackTrace ?: "FFmpeg lỗi mã ${rc?.value}")
            }
        }
    }

    fun trimVideo(inputPath: String, startSec: Float, durationSec: Float, outputPath: String, onComplete: (success: Boolean, message: String) -> Unit) {
        FFmpegKit.executeAsync("-y -ss $startSec -i \"$inputPath\" -t $durationSec -c:v libx264 -preset veryfast -crf 18 -c:a aac -b:a 192k \"$outputPath\"") { session ->
            val rc = session.returnCode
            if (ReturnCode.isSuccess(rc)) {
                onComplete(true, outputPath)
            } else {
                onComplete(false, session.failStackTrace ?: "FFmpeg lỗi mã ${rc?.value}")
            }
        }
    }
}

object LivePhotoFormatPackager {

    fun ensureJpegBytes(raw: ByteArray): ByteArray {
        if (raw.size >= 2 && (raw[0].toInt() and 0xFF) == 0xFF && (raw[1].toInt() and 0xFF) == 0xD8) {
            return raw
        }
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
        if (bmp != null) {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 98, out)
            bmp.recycle()
            return out.toByteArray()
        }
        return raw
    }

    /**
     * Saves an authentic Vivo OriginOS v2200 Live Photo pair (IMG_...jpg + IMG_...mp4) to DCIM/Camera
     * with vivoMediaExtInfo UUID box + cameralbum! magic trailer + OEM live_photo MediaStore column.
     */
    fun saveVivoV2200LivePhoto(ctx: Context, rawJpeg: ByteArray, mp4File: File, pairBase: String): String? {
        return try {
            val nowDate = Date()
            val exifDateStr = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(nowDate)
            val jpegBytes = injectVivoExif(ctx, ensureJpegBytes(rawJpeg), exifDateStr)
            val liveId28 = generateVivoLiveId28()
            val jpgTrailer = buildVivoJpgTrailerV2200(liveId28)
            val mp4UuidBox = buildVivoMp4UuidBoxV2200(liveId28)
            val nowMs = System.currentTimeMillis()
            val nowSec = nowMs / 1000L

            val iCv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$pairBase.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
                put(MediaStore.Images.Media.DATE_MODIFIED, nowSec)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/Camera")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val imgUri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, iCv) ?: return null
            BufferedOutputStream(ctx.contentResolver.openOutputStream(imgUri), 262144).use { ios ->
                ios.write(jpegBytes)
                ios.write(jpgTrailer)
                ios.flush()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                iCv.clear()
                iCv.put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
                iCv.put(MediaStore.Images.Media.DATE_MODIFIED, nowSec)
                iCv.put(MediaStore.Images.Media.IS_PENDING, 0)
                ctx.contentResolver.update(imgUri, iCv, null, null)
            }
            tryBindVivoLivePhotoColumn(ctx, imgUri, liveId28)

            val vCv = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$pairBase.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.DATE_TAKEN, nowMs)
                put(MediaStore.Video.Media.DATE_MODIFIED, nowSec)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/Camera")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val vidUri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, vCv)
            if (vidUri != null) {
                BufferedOutputStream(ctx.contentResolver.openOutputStream(vidUri), 262144).use { vos ->
                    FileInputStream(mp4File).use { fis ->
                        val buf = ByteArray(262144)
                        while (true) {
                            val r = fis.read(buf)
                            if (r <= 0) break
                            vos.write(buf, 0, r)
                        }
                    }
                    vos.write(mp4UuidBox)
                    vos.flush()
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vCv.clear()
                    vCv.put(MediaStore.Video.Media.IS_PENDING, 0)
                    ctx.contentResolver.update(vidUri, vCv, null, null)
                }
                tryBindVivoLivePhotoColumn(ctx, vidUri, liveId28)
            }
            imgUri.toString()
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Saves an authentic Xiaomi HyperOS/MIUI Motion Photo (MVIMG_*.jpg with Exif 0x8897=1 + dual MotionPhoto/MicroVideo XMP) to DCIM/Camera.
     */
    fun saveXiaomiMvimgLivePhoto(ctx: Context, rawJpeg: ByteArray, mp4File: File, displayName: String): String? {
        return try {
            val nowDate = Date()
            val exifDateStr = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(nowDate)
            val jpegBytes = ensureJpegBytes(rawJpeg)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts)
            val w = opts.outWidth.coerceAtLeast(1)
            val h = opts.outHeight.coerceAtLeast(1)

            val mp4Len = mp4File.length()
            val exifApp1 = buildXiaomiExifApp1(w, h, exifDateStr)
            val xmpApp1 = buildMotionPhotoXmpApp1(mp4Len)
            val packagedJpg = stripAndInjectXiaomiHeaders(jpegBytes, exifApp1, xmpApp1)

            val nowMs = System.currentTimeMillis()
            val nowSec = nowMs / 1000L
            val finalName = if (displayName.startsWith("MVIMG_")) displayName else "MVIMG_$displayName"
            val cv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, if (finalName.endsWith(".jpg", true)) finalName else "$finalName.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
                put(MediaStore.Images.Media.DATE_MODIFIED, nowSec)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/Camera")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val imgUri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return null
            BufferedOutputStream(ctx.contentResolver.openOutputStream(imgUri), 262144).use { os ->
                os.write(packagedJpg)
                FileInputStream(mp4File).use { fis ->
                    val buf = ByteArray(262144)
                    while (true) {
                        val r = fis.read(buf)
                        if (r <= 0) break
                        os.write(buf, 0, r)
                    }
                }
                os.flush()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cv.clear()
                cv.put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
                cv.put(MediaStore.Images.Media.DATE_MODIFIED, nowSec)
                cv.put(MediaStore.Images.Media.IS_PENDING, 0)
                ctx.contentResolver.update(imgUri, cv, null, null)
            }
            imgUri.toString()
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 100% Native Android MediaExtractor + MediaMuxer lossless MP4 trimmer (zero FFmpeg dependency!).
     */
    fun trimMp4NativeMediaMuxer(srcFile: File, outFile: File, startMs: Long, endMs: Long, muteAudio: Boolean): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(srcFile.absolutePath)
            var videoTrack = -1
            var audioTrack = -1
            var rotation = 0
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoTrack == -1) {
                    videoTrack = i
                    if (fmt.containsKey(MediaFormat.KEY_ROTATION)) rotation = fmt.getInteger(MediaFormat.KEY_ROTATION)
                } else if (mime.startsWith("audio/") && audioTrack == -1 && !muteAudio) {
                    audioTrack = i
                }
            }
            if (videoTrack == -1) return false

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (rotation != 0) muxer.setOrientationHint(rotation)
            val muxVideo = muxer.addTrack(extractor.getTrackFormat(videoTrack))
            val muxAudio = if (audioTrack != -1) muxer.addTrack(extractor.getTrackFormat(audioTrack)) else -1
            muxer.start()

            val startUs = (startMs * 1000L).coerceAtLeast(0L)
            val endUs = (endMs * 1000L).coerceAtLeast(startUs + 500_000L)
            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            // Video samples
            extractor.selectTrack(videoTrack)
            if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var firstVideoPts = -1L
            while (true) {
                info.offset = 0
                info.size = extractor.readSampleData(buf, 0)
                if (info.size < 0) break
                val pts = extractor.sampleTime
                if (pts > endUs) break
                if (firstVideoPts < 0L) firstVideoPts = pts
                info.presentationTimeUs = (pts - firstVideoPts).coerceAtLeast(0L)
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(muxVideo, buf, info)
                extractor.advance()
            }
            extractor.unselectTrack(videoTrack)

            // Audio samples
            if (audioTrack != -1 && muxAudio != -1) {
                extractor.selectTrack(audioTrack)
                if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val basePts = if (firstVideoPts >= 0L) firstVideoPts else startUs
                while (true) {
                    info.offset = 0
                    info.size = extractor.readSampleData(buf, 0)
                    if (info.size < 0) break
                    val pts = extractor.sampleTime
                    if (pts > endUs) break
                    if (pts >= basePts) {
                        info.presentationTimeUs = (pts - basePts).coerceAtLeast(0L)
                        info.flags = extractor.sampleFlags
                        muxer.writeSampleData(muxAudio, buf, info)
                    }
                    extractor.advance()
                }
                extractor.unselectTrack(audioTrack)
            }

            muxer.stop()
            outFile.exists() && outFile.length() > 1024
        } catch (_: Throwable) {
            false
        } finally {
            try { muxer?.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
        }
    }

    fun extractCoverJpegNative(videoFile: File, timeMs: Long): ByteArray? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(videoFile.absolutePath)
            val bmp = mmr.getFrameAtTime((timeMs * 1000L).coerceAtLeast(0L), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: mmr.getFrameAtTime(0L)
                ?: return null
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 96, baos)
            bmp.recycle()
            baos.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            try { mmr.release() } catch (_: Throwable) {}
        }
    }

    private fun injectVivoExif(ctx: Context, jpegBytes: ByteArray, exifDateStr: String): ByteArray {
        val tmp = File(ctx.cacheDir, "exif_${System.currentTimeMillis()}.jpg")
        return try {
            FileOutputStream(tmp).use { it.write(jpegBytes) }
            val exif = ExifInterface(tmp.absolutePath)
            exif.setAttribute(ExifInterface.TAG_MAKE, "vivo")
            exif.setAttribute(ExifInterface.TAG_MODEL, Build.MODEL ?: "vivo X200 Pro")
            exif.setAttribute(ExifInterface.TAG_DATETIME, exifDateStr)
            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDateStr)
            exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, exifDateStr)
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            exif.saveAttributes()
            tmp.readBytes()
        } catch (_: Throwable) {
            jpegBytes
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun generateVivoLiveId28(): String {
        val rng = SecureRandom()
        val sb = StringBuilder(28)
        sb.append('-')
        repeat(9) { sb.append(rng.nextInt(10)) }
        val alnum = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
        repeat(8) { sb.append(alnum[rng.nextInt(alnum.length)]) }
        sb.append("0000000000")
        return sb.toString()
    }

    private fun buildVivoJpgTrailerV2200(liveId28: String): ByteArray {
        val jsonOnly = "{\"com.vivo.gallery.livephoto.source\":11,\"com.android.camera.livephoto\":\"$liveId28\",\"version\":2200}"
        val jsonBytes = jsonOnly.toByteArray(Charsets.US_ASCII)
        val magic = byteArrayOf(
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            0x1B, 0x2A, 0x39, 0x48, 0x57, 0x66, 0x75, 0x84.toByte(),
            0x93.toByte(), 0xA2.toByte(), 0xB3.toByte()
        )
        val idBytes = liveId28.toByteArray(Charsets.US_ASCII)
        val idSectionLen = idBytes.size + magic.size + 4
        val out = ByteArrayOutputStream(4 + jsonBytes.size + 64)
        out.write("vivo".toByteArray(Charsets.US_ASCII))
        out.write(jsonBytes)
        writeBeInt(out, jsonBytes.size)
        out.write("cameralbum!".toByteArray(Charsets.US_ASCII))
        writeBeInt(out, idSectionLen)
        out.write(idBytes)
        out.write(magic)
        return out.toByteArray()
    }

    private fun buildVivoMp4UuidBoxV2200(liveId28: String): ByteArray {
        val jsonOnly = "{\"com.vivo.gallery.livephoto.source\":11,\"com.android.camera.imageTime\":59,\"com.android.camera.livephoto\":\"$liveId28\",\"version\":2200}"
        val jsonBytes = jsonOnly.toByteArray(Charsets.US_ASCII)
        val magic = byteArrayOf(
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            0x1B, 0x2A, 0x39, 0x48, 0x57, 0x66, 0x75, 0x84.toByte(),
            0x93.toByte(), 0xA2.toByte(), 0xB3.toByte()
        )
        val idBytes = liveId28.toByteArray(Charsets.US_ASCII)
        val idSectionLen = idBytes.size + magic.size + 4
        val payload = ByteArrayOutputStream(4 + jsonBytes.size + 64)
        payload.write("vivo".toByteArray(Charsets.US_ASCII))
        payload.write(jsonBytes)
        writeBeInt(payload, jsonBytes.size)
        payload.write("cameralbum!".toByteArray(Charsets.US_ASCII))
        writeBeInt(payload, idSectionLen)
        payload.write(idBytes)
        payload.write(magic)
        val payloadBytes = payload.toByteArray()

        val totalLen = 4 + 4 + 16 + payloadBytes.size
        val out = ByteArrayOutputStream(totalLen)
        writeBeInt(out, totalLen)
        out.write("uuid".toByteArray(Charsets.US_ASCII))
        out.write("vivoMediaExtInfo".toByteArray(Charsets.US_ASCII))
        out.write(payloadBytes)
        return out.toByteArray()
    }

    private fun tryBindVivoLivePhotoColumn(ctx: Context, mediaUri: Uri, liveId28: String) {
        try {
            val liveCv = ContentValues().apply { put("live_photo", liveId28) }
            ctx.contentResolver.update(mediaUri, liveCv, null, null)
        } catch (_: Throwable) {}
    }

    private fun writeBeShort(out: ByteArrayOutputStream, v: Int) {
        out.write((v shr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeBeInt(out: ByteArrayOutputStream, v: Int) {
        out.write((v shr 24) and 0xFF)
        out.write((v shr 16) and 0xFF)
        out.write((v shr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeTiffEntry(out: ByteArrayOutputStream, tag: Int, type: Int, count: Int, valueOrOffset: Int) {
        writeBeShort(out, tag)
        writeBeShort(out, type)
        writeBeInt(out, count)
        writeBeInt(out, valueOrOffset)
    }

    private fun buildXiaomiExifApp1(width: Int, height: Int, exifDateStr: String): ByteArray {
        val makeBytes = "Xiaomi\u0000".toByteArray(Charsets.US_ASCII)
        val rawModel = Build.MODEL?.trim()?.takeIf { it.length >= 4 } ?: "Xiaomi Phone"
        val modelBytes = "$rawModel\u0000".toByteArray(Charsets.US_ASCII)
        val safeDate = if (exifDateStr.length == 19) exifDateStr else "2026:01:01 00:00:00"
        val dateBytes = "$safeDate\u0000".toByteArray(Charsets.US_ASCII)

        val ifd0Offset = 8
        val ifd0Count = 7
        val exifIfdOffset = ifd0Offset + 2 + (ifd0Count * 12) + 4
        val exifIfdCount = 6
        val dataOffset = exifIfdOffset + 2 + (exifIfdCount * 12) + 4

        val makeOff = dataOffset
        val modelOff = makeOff + makeBytes.size
        val dateOff = modelOff + modelBytes.size

        val tiff = ByteArrayOutputStream(dateOff + dateBytes.size + 16)
        tiff.write('M'.code); tiff.write('M'.code)
        writeBeShort(tiff, 42)
        writeBeInt(tiff, ifd0Offset)

        writeBeShort(tiff, ifd0Count)
        writeTiffEntry(tiff, 0x0100, 4, 1, width.coerceAtLeast(1))
        writeTiffEntry(tiff, 0x0101, 4, 1, height.coerceAtLeast(1))
        writeTiffEntry(tiff, 0x010F, 2, makeBytes.size, makeOff)
        writeTiffEntry(tiff, 0x0110, 2, modelBytes.size, modelOff)
        writeTiffEntry(tiff, 0x0112, 3, 1, 1 shl 16)
        writeTiffEntry(tiff, 0x0132, 2, dateBytes.size, dateOff)
        writeTiffEntry(tiff, 0x8769, 4, 1, exifIfdOffset)
        writeBeInt(tiff, 0)

        // ExifIFD with Xiaomi Motion Photo tag 0x8897 (34967) = 1
        writeBeShort(tiff, exifIfdCount)
        writeTiffEntry(tiff, 0x8897, 1, 1, 0x01000000)
        writeTiffEntry(tiff, 0x9000, 7, 4, 0x30323230)
        writeTiffEntry(tiff, 0x9003, 2, dateBytes.size, dateOff)
        writeTiffEntry(tiff, 0x9004, 2, dateBytes.size, dateOff)
        writeTiffEntry(tiff, 0xA002, 4, 1, width.coerceAtLeast(1))
        writeTiffEntry(tiff, 0xA003, 4, 1, height.coerceAtLeast(1))
        writeBeInt(tiff, 0)

        tiff.write(makeBytes)
        tiff.write(modelBytes)
        tiff.write(dateBytes)
        val tiffBytes = tiff.toByteArray()

        val exifHeader = byteArrayOf('E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0)
        val segLen = 2 + exifHeader.size + tiffBytes.size
        val app1 = ByteArrayOutputStream(segLen + 2)
        app1.write(0xFF); app1.write(0xE1)
        writeBeShort(app1, segLen)
        app1.write(exifHeader)
        app1.write(tiffBytes)
        return app1.toByteArray()
    }

    private fun buildMotionPhotoXmpApp1(mp4Length: Long): ByteArray {
        val xmp = "<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>" +
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"Adobe XMP Core 5.1.0-jc003\">" +
            "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description rdf:about=\"\" " +
            "xmlns:GCamera=\"http://ns.google.com/photos/1.0/camera/\" " +
            "xmlns:Camera=\"http://ns.google.com/photos/1.0/camera/\" " +
            "xmlns:Container=\"http://ns.google.com/photos/1.0/container/\" " +
            "xmlns:Item=\"http://ns.google.com/photos/1.0/container/item/\" " +
            "Camera:MotionPhoto=\"1\" " +
            "Camera:MotionPhotoVersion=\"1\" " +
            "Camera:MotionPhotoPresentationTimestampUs=\"0\" " +
            "GCamera:MicroVideo=\"1\" " +
            "GCamera:MicroVideoVersion=\"1\" " +
            "GCamera:MicroVideoOffset=\"$mp4Length\" " +
            "GCamera:MicroVideoPresentationTimestampUs=\"0\">" +
            "<Container:Directory><rdf:Seq>" +
            "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Mime=\"image/jpeg\" Item:Semantic=\"Primary\" Item:Length=\"0\" Item:Padding=\"0\"/></rdf:li>" +
            "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Mime=\"video/mp4\" Item:Semantic=\"MotionPhoto\" Item:Length=\"$mp4Length\" Item:Padding=\"0\"/></rdf:li>" +
            "</rdf:Seq></Container:Directory>" +
            "</rdf:Description></rdf:RDF></x:xmpmeta>" +
            "<?xpacket end=\"w\"?>"
        val ns = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.UTF_8)
        val xmpBytes = xmp.toByteArray(Charsets.UTF_8)
        val segLen = 2 + ns.size + xmpBytes.size
        val app1 = ByteArrayOutputStream(segLen + 2)
        app1.write(0xFF); app1.write(0xE1)
        writeBeShort(app1, segLen)
        app1.write(ns)
        app1.write(xmpBytes)
        return app1.toByteArray()
    }

    private fun stripAndInjectXiaomiHeaders(jpegBytes: ByteArray, exifApp1: ByteArray, xmpApp1: ByteArray): ByteArray {
        if (jpegBytes.size < 4 || (jpegBytes[0].toInt() and 0xFF) != 0xFF || (jpegBytes[1].toInt() and 0xFF) != 0xD8) {
            return jpegBytes
        }
        val out = ByteArrayOutputStream(jpegBytes.size + exifApp1.size + xmpApp1.size)
        out.write(0xFF); out.write(0xD8)
        var inserted = false
        var pos = 2
        while (pos + 2 <= jpegBytes.size) {
            if ((jpegBytes[pos].toInt() and 0xFF) != 0xFF) {
                out.write(jpegBytes, pos, jpegBytes.size - pos)
                return out.toByteArray()
            }
            val marker = jpegBytes[pos + 1].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) {
                if (!inserted) {
                    out.write(exifApp1); out.write(xmpApp1); inserted = true
                }
                out.write(jpegBytes, pos, jpegBytes.size - pos)
                return out.toByteArray()
            }
            if ((marker in 0xD0..0xD8) || marker == 0x01 || marker == 0x00) {
                out.write(jpegBytes, pos, 2); pos += 2; continue
            }
            if (pos + 4 > jpegBytes.size) break
            val segLen = ((jpegBytes[pos + 2].toInt() and 0xFF) shl 8) or (jpegBytes[pos + 3].toInt() and 0xFF)
            val totalSeg = 2 + segLen
            if (segLen < 2 || pos + totalSeg > jpegBytes.size) {
                if (!inserted) {
                    out.write(exifApp1); out.write(xmpApp1); inserted = true
                }
                out.write(jpegBytes, pos, jpegBytes.size - pos)
                return out.toByteArray()
            }
            // Strip existing APP1 (EXIF/XMP) so our clean Xiaomi 0x8897 EXIF + MotionPhoto XMP take precedence
            if (marker == 0xE1) {
                if (!inserted) {
                    out.write(exifApp1); out.write(xmpApp1); inserted = true
                }
                pos += totalSeg
                continue
            }
            // Keep APP0 (JFIF) before inserting EXIF/XMP
            out.write(jpegBytes, pos, totalSeg)
            if (marker == 0xE0 && !inserted) {
                out.write(exifApp1); out.write(xmpApp1); inserted = true
            }
            pos += totalSeg
        }
        if (!inserted) {
            out.write(exifApp1); out.write(xmpApp1)
        }
        return out.toByteArray()
    }
}
