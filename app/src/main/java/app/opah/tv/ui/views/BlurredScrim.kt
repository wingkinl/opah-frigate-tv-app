package app.opah.tv.ui.views

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View

/**
 * Blurred-snapshot scrim (build 34) — self-contained unit, easy to undo.
 *
 * When the nav rail opens, the settings behind it are dimmed but still
 * readable through the rail's translucent glass, which is what makes the
 * old flat dim feel "not enough": a flat dim lowers brightness but leaves
 * every letter edge sharp, so the eye still reads the text behind the rail.
 * Blurring the snapshot destroys those edges, so the content behind the
 * rail stops competing with the rail's own labels.
 *
 * True live backdrop blur (RenderEffect) needs API 31+ and the Shield is
 * API 30, so this is a still image instead: the content host is captured
 * into a heavily downscaled bitmap, box-blurred, and shown as the scrim
 * layer. That is fine because while the rail is open the content behind
 * it is not interactable (the scrim blocks taps) and does not change.
 *
 * No RenderScript (deprecated, overkill) and no RenderEffect (API 31+).
 * A pure-Kotlin separable box blur on the ~320px-wide bitmap runs in a
 * few milliseconds on the UI thread, so no background thread is needed.
 *
 * REVERT: flip USE_BLURRED_SCRIM to false in NativeRootLayout.kt (one
 * line), or delete this file plus the native_nav_scrim_blur /
 * native_nav_scrim_tint views in native_opah_root.xml and the
 * show/hideNavigationScrim calls in NativeRootLayout.kt. The plain
 * 45% black scrim (native_nav_scrim) is untouched and remains the
 * fallback whenever capture fails.
 */
object BlurredScrim {

    /** Dark tint drawn over the blurred snapshot so rail text reads well.
     *  Single named constant: tune this one value to change the dim. */
    const val BLURRED_SCRIM_TINT_ALPHA = 0.30f

    /** Capture width: the content host (~1830px wide at 1080p) is drawn
     *  into a bitmap about this wide, i.e. roughly 1/6 scale. Upscaling
     *  the small blurred bitmap back to full size adds extra softness. */
    private const val TARGET_WIDTH_PX = 320

    /** Aerial-tv scale of work: 3 passes of a radius-7 box blur. One
     *  pass is a horizontal sweep plus a vertical sweep. */
    private const val BLUR_RADIUS = 7
    private const val BLUR_PASSES = 3

    /**
     * Captures the [target] view's on-screen rect out of its [root]
     * (which draws the wallpaper behind the content as well as the
     * content itself), downscaled and box-blurred.
     *
     * Returns null on any failure (zero size, allocation failure, draw
     * failure) — the caller must fall back to the plain scrim. Never
     * throws.
     *
     * Must be called on the UI thread: drawing a view to a Canvas is a
     * UI-thread operation. The blur itself is small enough to run inline.
     */
    fun captureBlurred(root: View, target: View): Bitmap? {
        return try {
            val width = target.width
            val height = target.height
            if (width <= 0 || height <= 0) return null
            val scale = (TARGET_WIDTH_PX / width.toFloat()).coerceAtMost(1f)
            val bitmapWidth = (width * scale).toInt().coerceAtLeast(1)
            val bitmapHeight = (height * scale).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
            val rootPos = IntArray(2)
            val targetPos = IntArray(2)
            root.getLocationOnScreen(rootPos)
            target.getLocationOnScreen(targetPos)
            // Scale first, then translate by the (negative) offset: the
            // translate is applied in scaled space, so this maps the
            // target's on-screen rect exactly onto the bitmap.
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            canvas.translate(
                (rootPos[0] - targetPos[0]).toFloat(),
                (rootPos[1] - targetPos[1]).toFloat(),
            )
            root.draw(canvas)
            blurInPlace(bitmap, BLUR_RADIUS, BLUR_PASSES)
            bitmap
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    /** Separable sliding-window box blur, applied in place. Each pass is
     *  one horizontal sweep plus one vertical sweep; [passes] of radius
     *  [radius] approximates a Gaussian blur. Alpha is blurred along with
     *  colour so translucent regions stay consistent. */
    fun blurInPlace(bitmap: Bitmap, radius: Int, passes: Int) {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 1 || height <= 1 || radius < 1 || passes < 1) return
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val scratch = IntArray(width * height)
        repeat(passes) {
            boxBlurHorizontal(pixels, scratch, width, height, radius)
            boxBlurVertical(scratch, pixels, width, height, radius)
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
        val divisor = radius * 2 + 1
        for (y in 0 until height) {
            val row = y * width
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val pixel = src[row + i.coerceIn(0, width - 1)]
                a += (pixel ushr 24) and 0xFF
                r += (pixel shr 16) and 0xFF
                g += (pixel shr 8) and 0xFF
                b += pixel and 0xFF
            }
            for (x in 0 until width) {
                dst[row + x] = ((a / divisor) shl 24) or
                    ((r / divisor) shl 16) or
                    ((g / divisor) shl 8) or
                    (b / divisor)
                val outPixel = src[row + (x - radius).coerceIn(0, width - 1)]
                val inPixel = src[row + (x + radius + 1).coerceIn(0, width - 1)]
                a += ((inPixel ushr 24) and 0xFF) - ((outPixel ushr 24) and 0xFF)
                r += ((inPixel shr 16) and 0xFF) - ((outPixel shr 16) and 0xFF)
                g += ((inPixel shr 8) and 0xFF) - ((outPixel shr 8) and 0xFF)
                b += (inPixel and 0xFF) - (outPixel and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
        val divisor = radius * 2 + 1
        for (x in 0 until width) {
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val pixel = src[i.coerceIn(0, height - 1) * width + x]
                a += (pixel ushr 24) and 0xFF
                r += (pixel shr 16) and 0xFF
                g += (pixel shr 8) and 0xFF
                b += pixel and 0xFF
            }
            for (y in 0 until height) {
                dst[y * width + x] = ((a / divisor) shl 24) or
                    ((r / divisor) shl 16) or
                    ((g / divisor) shl 8) or
                    (b / divisor)
                val outPixel = src[(y - radius).coerceIn(0, height - 1) * width + x]
                val inPixel = src[(y + radius + 1).coerceIn(0, height - 1) * width + x]
                a += ((inPixel ushr 24) and 0xFF) - ((outPixel ushr 24) and 0xFF)
                r += ((inPixel shr 16) and 0xFF) - ((outPixel shr 16) and 0xFF)
                g += ((inPixel shr 8) and 0xFF) - ((outPixel shr 8) and 0xFF)
                b += (inPixel and 0xFF) - (outPixel and 0xFF)
            }
        }
    }
}
