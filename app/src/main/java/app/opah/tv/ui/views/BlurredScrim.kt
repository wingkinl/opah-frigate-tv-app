package app.opah.tv.ui.views

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import app.opah.tv.data.model.AppSettings
import app.opah.tv.data.model.BlurredScrimDefaults
import app.opah.tv.data.model.DevRailStyle

/**
 * Blurred-snapshot scrim (build 34; tunable from the Dev settings page
 * since build 35) — self-contained unit, easy to undo.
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
 * A pure-Kotlin separable box blur on the ~300px-wide bitmap runs in a
 * few milliseconds on the UI thread, so no background thread is needed.
 *
 * TUNING (build 35): the blur radius, capture downscale, tint, and the
 * on/off switch live on the Dev settings page and are persisted in
 * AppSettings. NativeOpahController.render() calls applySettings() on
 * every state update, so a change takes effect on the next rail open
 * (the snapshot is captured when the rail opens). Defaults are
 * BlurredScrimDefaults — the user's tuned values from build-35 testing
 * (radius 2, downscale 4, tint 30%), not the build-34 defaults
 * (radius 7, downscale 6).
 *
 * RAIL STYLE (build 37, DEV-ONLY): when the Dev rail style is
 * DARKER_TINT the tint is fixed at DevRailStyle.DARKER_TINT_PERCENT
 * (55%), overriding the Dev tint control while that style is active;
 * the tint control still sets the tint for the other four styles.
 *
 * REVERT: turn the blurred scrim off on the Dev page (or flip
 * BlurredScrimDefaults.ENABLED to false) and the old plain 45% black
 * scrim is used again. Full removal: delete the Dev section (see the
 * removal steps in the build-35 report) and restore fixed constants
 * here. The plain 45% black scrim (native_nav_scrim) is
 * untouched and remains the fallback whenever capture fails.
 */
object BlurredScrim {

    /** Box-blur passes per capture. Not exposed in Dev: 3 passes of the
     *  chosen radius is the aerial-tv scale of work. */
    private const val BLUR_PASSES = 3

    /** Live tuning values (build 35). Defaults are BlurredScrimDefaults
     *  (the user's tuned values: radius 2, downscale 4, tint 30%);
     *  persisted Dev settings, so a change takes effect on the next rail
     *  open. @Volatile because the controller writes them from the
     *  state-flow collector while the rail reads them on the UI thread. */
    @Volatile var blurRadius: Int = BlurredScrimDefaults.RADIUS
    @Volatile var captureDownscale: Int = BlurredScrimDefaults.CAPTURE_DOWNSCALE
    @Volatile var tintAlpha: Float = BlurredScrimDefaults.TINT_PERCENT / 100f
    @Volatile var enabled: Boolean = BlurredScrimDefaults.ENABLED

    /**
     * Copies the persisted Dev blur settings into the live tuning values.
     * Out-of-range stored values are clamped (or fall back to the
     * default downscale) — the blur never sees an invalid value.
     * Called from NativeOpahController.render() on every state update.
     */
    fun applySettings(settings: AppSettings) {
        blurRadius = settings.devBlurRadius.coerceIn(
            BlurredScrimDefaults.MIN_RADIUS,
            BlurredScrimDefaults.MAX_RADIUS,
        )
        captureDownscale = settings.devBlurCaptureDownscale
            .takeIf { it in BlurredScrimDefaults.CAPTURE_DOWNSCALE_OPTIONS }
            ?: BlurredScrimDefaults.CAPTURE_DOWNSCALE
        // Build 37 (DEV-ONLY): the DARKER_TINT rail style fixes the scrim
        // tint at 55%, overriding the Dev tint control while active.
        // The tint control still sets the tint for the other styles.
        tintAlpha = if (settings.devRailStyle == DevRailStyle.DARKER_TINT) {
            DevRailStyle.DARKER_TINT_PERCENT / 100f
        } else {
            settings.devBlurTintPercent.coerceIn(
                BlurredScrimDefaults.MIN_TINT_PERCENT,
                BlurredScrimDefaults.MAX_TINT_PERCENT,
            ) / 100f
        }
        enabled = settings.devBlurredScrimEnabled
    }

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
            // Downscale divisor from the Dev settings (default 4): the
            // content host (~1830px wide at 1080p) is drawn into a bitmap
            // about width/downscale wide (~458px at the default). Upscaling
            // the small blurred bitmap back to full size adds extra
            // softness; a larger divisor means a smaller capture and more
            // blur. Build 34 used a fixed 320px target (~5.7x); 6 was the
            // nearest offered divisor to it — the user-tuned default 4 is
            // less downscaled (sharper capture, lighter blur) than build 34.
            val scale = (1f / captureDownscale.coerceAtLeast(1)).coerceAtMost(1f)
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
            blurInPlace(bitmap, blurRadius, BLUR_PASSES)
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
