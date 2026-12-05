package com.luni.mediacenter

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Custom app icon. Android doesn't let an app change its own launcher icon, so the picked image is
 * saved here and added to the home screen as a pinned shortcut that opens the app (and can be updated later).
 */
object AppIcon {
    private const val SHORTCUT_ID = "luni_custom_icon"
    private const val SIZE = 432   // 108dp adaptive-icon canvas at xxxhdpi

    fun file(ctx: Context) = File(ctx.filesDir, "app_icon.png")
    fun has(ctx: Context) = file(ctx).exists()
    fun version(ctx: Context) = file(ctx).lastModified()

    /** Reads the picked image, crops it to a centered square and stores it as the icon. */
    suspend fun import(ctx: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val cr = ctx.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= SIZE && bounds.outHeight / (sample * 2) >= SIZE) sample *= 2
            val src = cr.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: error("can't read that image")
            val side = minOf(src.width, src.height)
            val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val out = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
            file(ctx).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        }.getOrDefault(false)
    }

    private fun isPinned(ctx: Context) =
        ShortcutManagerCompat.getShortcuts(ctx, ShortcutManagerCompat.FLAG_MATCH_PINNED).any { it.id == SHORTCUT_ID }

    private fun shortcut(ctx: Context, icon: IconCompat): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(ctx, SHORTCUT_ID)
            .setShortLabel("Luni Media")
            .setLongLabel("Luni Media Center")
            .setIcon(icon)
            .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            .build()

    /** Adds the image as a home-screen icon, or updates it if it's already there. Returns a message for the user. */
    fun pin(ctx: Context): String {
        val bmp = BitmapFactory.decodeFile(file(ctx).path) ?: return "pick an image first"
        val sc = shortcut(ctx, IconCompat.createWithAdaptiveBitmap(bmp))
        return when {
            isPinned(ctx) -> { ShortcutManagerCompat.updateShortcuts(ctx, listOf(sc)); "home screen icon updated" }
            !ShortcutManagerCompat.isRequestPinShortcutSupported(ctx) -> "your launcher can't add shortcuts to the home screen"
            else -> { ShortcutManagerCompat.requestPinShortcut(ctx, sc, null); "confirm the prompt to add it to your home screen" }
        }
    }

    /** Forgets the custom image; an icon already on the home screen goes back to the default one. */
    fun reset(ctx: Context) {
        file(ctx).delete()
        if (isPinned(ctx)) {
            ShortcutManagerCompat.updateShortcuts(ctx, listOf(shortcut(ctx, IconCompat.createWithResource(ctx, R.mipmap.ic_launcher))))
        }
    }
}
