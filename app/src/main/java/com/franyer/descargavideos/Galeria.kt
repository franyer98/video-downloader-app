package com.franyer.descargavideos

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Los videos y audios que la app guardó en la galería (carpetas DescargaVideos). */
object Galeria {

    data class Resumen(val videos: Int, val audios: Int, val bytes: Long) {
        val total get() = videos + audios
    }

    private fun colecciones(): List<Pair<Uri, Boolean>> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) listOf(
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to true,
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to false,
        ) else emptyList()

    /** Archivos de Android 9 o menor, en las carpetas públicas. */
    @Suppress("DEPRECATION")
    private fun archivosViejos(): List<Pair<File, Boolean>> = listOf(
        Environment.DIRECTORY_MOVIES to true, Environment.DIRECTORY_MUSIC to false, Environment.DIRECTORY_DOWNLOADS to true,
    ).flatMap { (dir, esVideo) ->
        File(Environment.getExternalStoragePublicDirectory(dir), "DescargaVideos").listFiles()
            ?.filter { it.isFile }?.map { it to esVideo }.orEmpty()
    }

    /** Recorre cada archivo de la app en la galería: (uri o archivo, es video, peso). */
    private fun recorrer(ctx: Context, accion: (uri: Uri?, archivo: File?, esVideo: Boolean, bytes: Long) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            colecciones().forEach { (coleccion, esVideo) ->
                ctx.contentResolver.query(
                    coleccion,
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE),
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                    arrayOf("%DescargaVideos%"),
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        accion(ContentUris.withAppendedId(coleccion, c.getLong(0)), null, esVideo, c.getLong(1))
                    }
                }
            }
        } else {
            archivosViejos().forEach { (f, esVideo) -> accion(null, f, esVideo, f.length()) }
        }
    }

    fun resumen(ctx: Context): Resumen {
        var videos = 0
        var audios = 0
        var bytes = 0L
        runCatching {
            recorrer(ctx) { _, _, esVideo, b ->
                if (esVideo) videos++ else audios++
                bytes += b
            }
        }
        return Resumen(videos, audios, bytes)
    }

    /** Borra todo lo que la app guardó en la galería. Devuelve cuántos borró. */
    fun eliminarTodo(ctx: Context): Int {
        var borrados = 0
        runCatching {
            recorrer(ctx) { uri, archivo, _, _ ->
                val ok = runCatching {
                    when {
                        uri != null -> ctx.contentResolver.delete(uri, null, null) > 0
                        archivo != null -> archivo.delete().also {
                            android.media.MediaScannerConnection.scanFile(ctx, arrayOf(archivo.absolutePath), null, null)
                        }
                        else -> false
                    }
                }.getOrDefault(false)
                if (ok) borrados++
            }
        }
        return borrados
    }
}
