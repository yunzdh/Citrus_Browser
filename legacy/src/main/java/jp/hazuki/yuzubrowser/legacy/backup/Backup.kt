/*
 * Copyright (C) 2017-2021 Hazuki
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package jp.hazuki.yuzubrowser.legacy.backup

import android.content.Context
import android.net.Uri
import jp.hazuki.yuzubrowser.core.utility.extensions.forEach
import org.xmlpull.v1.XmlPullParserException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

fun BackupManager.backup(context: Context, uri: Uri): Boolean {
    try {
        val os = context.contentResolver.openOutputStream(uri) ?: return false
        ZipOutputStream(os).use { zip ->
            val rootUri = root.toURI()

            backUpFiles.forEach { file ->
                val name = rootUri.relativize(file.toURI()).toString()
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use {
                    it.copyTo(zip)
                }
            }
        }
        return true
    } catch (e: IOException) {
        return false
    }
}

private const val MAX_RESTORE_TOTAL_BYTES = 100L * 1024 * 1024
private const val MAX_RESTORE_ENTRIES = 10000

fun BackupManager.restore(context: Context, uri: Uri): Boolean {
    val tmpDir = File(context.cacheDir, "restore_tmp")
    try {
        val rootPath = root.canonicalPath
        val rootPrefix = rootPath + File.separator
        val ins = context.contentResolver.openInputStream(uri) ?: return false

        // Extract and validate everything into a temp directory first so a
        // corrupt or malicious archive cannot destroy the current data.
        tmpDir.deleteRecursively()
        tmpDir.mkdirs()
        val tmpPath = tmpDir.canonicalPath
        val tmpPrefix = tmpPath + File.separator
        var prefBytes: ByteArray? = null
        var totalBytes = 0L
        var entryCount = 0

        ZipInputStream(ins).use { zip ->
            zip.forEach {
                if (++entryCount > MAX_RESTORE_ENTRIES) {
                    throw IOException("Too many entries in backup")
                }
                val target = File(rootPath, it.name)
                if (!(target.canonicalPath + File.separator).startsWith(rootPrefix)) {
                    throw IOException("This file is not put in tmp folder. to:" + target.absolutePath)
                }
                val file = File(tmpPath, it.name)
                if (!(file.canonicalPath + File.separator).startsWith(tmpPrefix)) {
                    throw IOException("This file is not put in tmp folder. to:" + file.absolutePath)
                }
                if ("main_preference.xml".equals(file.name, ignoreCase = true) && !it.isDirectory) {
                    val out = ByteArrayOutputStream()
                    totalBytes += zip.copyLimitedTo(out, MAX_RESTORE_TOTAL_BYTES - totalBytes)
                    prefBytes = out.toByteArray()
                } else if (it.isDirectory) {
                    file.mkdirs()
                } else {
                    file.parentFile?.mkdirs()
                    file.outputStream().use { os ->
                        totalBytes += zip.copyLimitedTo(os, MAX_RESTORE_TOTAL_BYTES - totalBytes)
                    }
                }
            }
        }
        if (entryCount == 0) return false

        // Archive is valid: now replace the current data.
        cleanFiles()
        tmpDir.walkTopDown().forEach { src ->
            if (src == tmpDir) return@forEach
            val dest = File(rootPath, src.relativeTo(tmpDir).path)
            if (src.isDirectory) {
                dest.mkdirs()
            } else {
                if (dest.exists()) dest.deleteRecursively()
                dest.parentFile?.mkdirs()
                src.copyTo(dest, overwrite = true)
            }
        }
        prefBytes?.let { bytes ->
            val parser = PrefXmlParser(context, "main_preference")
            try {
                parser.load(ByteArrayInputStream(bytes))
            } catch (e: XmlPullParserException) {
                e.printStackTrace()
            }
        }
        return true
    } catch (e: IOException) {
        return false
    } finally {
        tmpDir.deleteRecursively()
    }
}

private fun ZipInputStream.copyLimitedTo(out: java.io.OutputStream, limit: Long): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var copied = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        copied += read
        if (copied > limit) throw IOException("Backup is too large")
        out.write(buffer, 0, read)
    }
    return copied
}
