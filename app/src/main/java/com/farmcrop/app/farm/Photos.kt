package com.farmcrop.app.farm

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

const val MAX_PHOTO_SIDE = 640

/** Size that fits in max × max. Never enlarges. */
fun fitInside(width: Int, height: Int, max: Int = MAX_PHOTO_SIDE): Pair<Int, Int> {
    val scale = minOf(1.0, max.toDouble() / max(width, height))
    return (width * scale).roundToInt() to (height * scale).roundToInt()
}

/** Turns a camera file into a small upright JPEG, so a year of photos stays small. */
fun shrinkPhoto(from: File, to: File) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(from.path, bounds)
    // Read at a rough size first; a full camera photo can be too big for the memory of a cheap phone.
    val rough = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (max(bounds.outWidth, bounds.outHeight) / (inSampleSize * 2) >= MAX_PHOTO_SIDE) inSampleSize *= 2
    }
    val photo = BitmapFactory.decodeFile(from.path, rough) ?: throw IOException("This photo cannot be read.")
    val (width, height) = fitInside(photo.width, photo.height)
    val upright = Matrix().apply { postRotate(ExifInterface(from).rotationDegrees.toFloat()) }
    val small = Bitmap.createScaledBitmap(photo, width, height, true)
    val result = Bitmap.createBitmap(small, 0, 0, width, height, upright, true)
    to.parentFile!!.mkdirs()
    to.outputStream().use { result.compress(Bitmap.CompressFormat.JPEG, 70, it) }
    from.delete()
}
