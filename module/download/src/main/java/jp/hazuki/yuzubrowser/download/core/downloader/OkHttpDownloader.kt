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

package jp.hazuki.yuzubrowser.download.core.downloader

import android.content.Context
import android.webkit.CookieManager
import androidx.documentfile.provider.DocumentFile
import jp.hazuki.yuzubrowser.core.MIME_TYPE_UNKNOWN
import jp.hazuki.yuzubrowser.core.utility.log.ErrorReport
import jp.hazuki.yuzubrowser.core.utility.storage.toDocumentFile
import jp.hazuki.yuzubrowser.download.TMP_FILE_SUFFIX
import jp.hazuki.yuzubrowser.download.core.data.DownloadFileInfo
import jp.hazuki.yuzubrowser.download.core.data.DownloadRequest
import jp.hazuki.yuzubrowser.download.core.utils.*
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.IOException
import java.net.HttpURLConnection

class OkHttpDownloader(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val info: DownloadFileInfo,
    private val downloadRequest: DownloadRequest,
) : Downloader {
    override var downloadListener: Downloader.DownloadListener? = null

    @Volatile
    private var abort = false

    @Volatile
    private var call: Call? = null

    override fun download(): Boolean {
        val rootFile = info.root.toDocumentFile(context)

        // Bytes already on disk from a previous attempt. In scoped storage
        // mode the partial download is the MediaStore file itself (root),
        // otherwise it is the ".yuzudownload" temp file next to the target.
        var offset = 0L
        val downloadFile: DocumentFile
        if (downloadRequest.isScopedStorageMode) {
            downloadFile = rootFile
            if (downloadRequest.isResume && info.resumable && rootFile.exists()) {
                offset = rootFile.length()
            }
        } else {
            val existTmp = rootFile.findFile("${info.name}$TMP_FILE_SUFFIX")

            if (downloadRequest.isResume && info.resumable && existTmp != null) {
                offset = existTmp.length()
            }

            val mimeType = if (info.mimeType.isNotEmpty()) info.mimeType else MIME_TYPE_UNKNOWN

            val tmpFile = existTmp ?: rootFile.createFile(mimeType, "${info.name}$TMP_FILE_SUFFIX")

            if (tmpFile == null) {
                info.state = DownloadFileInfo.STATE_UNKNOWN_ERROR
                downloadListener?.onFileDownloadFailed(info, "Unable to create file, file name:${info.name}")
                return false
            }

            downloadFile = tmpFile
        }

        if (offset < 0) {
            offset = 0
        }
        if (info.size > 0 && offset > info.size) {
            // Partial file is longer than the file on the server (it changed
            // or the partial is corrupt): restart cleanly instead of asking
            // for a range past the end. offset == size is kept, the server
            // answers 416 and the download is finalized below.
            offset = 0
        }
        info.currentSize = offset
        var progress = offset

        try {
            var retriedWithoutRange = false
            while (true) {
                if (abort) {
                    onAbort(downloadFile)
                    return false
                }
                val requestBuilder = Request.Builder()
                    .url(info.url)
                    .get()
                    .setCookie(CookieManager.getInstance().getCookie(info.url))
                    .setReferrer(downloadRequest.referrer)
                    .setUserAgent(context, downloadRequest.userAgent)

                if (offset > 0) {
                    // Open-ended range: from the first missing byte to EOF.
                    requestBuilder.header("Range", "bytes=$offset-")
                }

                val call = okHttpClient.newCall(requestBuilder.build())
                this.call = call
                val response = call.execute()

                if (response.code == HTTP_RANGE_NOT_SATISFIABLE) {
                    val total = response.contentRangeTotal
                    response.close()
                    if (offset > 0 && (total == offset || (total == null && info.size == offset))) {
                        // Everything is already downloaded, only the
                        // finalizing step was missed last time.
                        if (total != null) {
                            info.size = total
                        }
                        progress = offset
                        info.currentSize = progress
                        downloadListener?.onStartDownload(info)
                        break
                    }
                    if (offset > 0 && !retriedWithoutRange) {
                        // Partial file does not match the server file anymore.
                        offset = 0
                        progress = 0
                        info.currentSize = 0
                        retriedWithoutRange = true
                        continue
                    }
                    throw DownloadException("failed connect response:${response.code}\nat:${info.url}")
                }

                if (response.code != HttpURLConnection.HTTP_OK &&
                        response.code != HttpURLConnection.HTTP_PARTIAL) {
                    val code = response.code
                    response.close()
                    if (info.resumable && offset > 0) {
                        // Keep the partial file so the user can resume later.
                        info.state = DownloadFileInfo.STATE_UNKNOWN_ERROR or DownloadFileInfo.STATE_PAUSED
                    } else {
                        info.state = DownloadFileInfo.STATE_UNKNOWN_ERROR
                        if (downloadFile.exists()) {
                            downloadFile.delete()
                        }
                    }
                    downloadListener?.onFileDownloadFailed(info, "failed connect response:$code\nat:${info.url}")
                    return false
                }

                val append: Boolean
                if (response.code == HttpURLConnection.HTTP_PARTIAL) {
                    val start = response.contentRangeStart
                    if ((start != null && start != offset) || (start == null && offset > 0)) {
                        // Server sent a different range than requested (or
                        // none at all): appending would corrupt the file.
                        response.close()
                        if (!retriedWithoutRange) {
                            offset = 0
                            progress = 0
                            info.currentSize = 0
                            retriedWithoutRange = true
                            continue
                        }
                        throw DownloadException("Unexpected Content-Range start:$start expected:$offset\nat:${info.url}")
                    }
                    append = offset > 0
                    info.resumable = true
                    val total = response.contentRangeTotal
                    if (total != null && total > 0) {
                        info.size = total
                    } else if (response.contentLength >= 0) {
                        info.size = offset + response.contentLength
                    }
                } else {
                    // HTTP_OK: a full body. If a range was requested the
                    // server ignored it, so the partial file is truncated
                    // ("w" below) and progress starts over from zero.
                    if (offset > 0) {
                        offset = 0
                        progress = 0
                        info.currentSize = 0
                        info.resumable = false
                    }
                    append = false
                    if (response.contentLength >= 0) {
                        info.size = response.contentLength
                    }
                    if (!info.resumable) {
                        info.resumable = response.isResumable
                    }
                }

                val mode = if (append) "wa" else "w"
                val os = context.contentResolver.openOutputStream(downloadFile.uri, mode)
                if (os == null) {
                    response.close()
                    throw DownloadException("Can not open file. mimetype:${info.mimeType}, filename:${info.name}$TMP_FILE_SUFFIX, Exists:${rootFile.exists()}, Writable:${rootFile.canWrite()}, Uri:${rootFile.uri}")
                }

                response.use {
                    BufferedOutputStream(os).use { out ->
                        val body = response.body
                            ?: throw DownloadException("Response has no body. filename:${info.name}")
                        body.source().use { source ->
                            downloadListener?.onStartDownload(info)
                            var len: Int
                            val buffer = ByteArray(BUFFER_SIZE)
                            var oldProgress = progress
                            var oldSec = System.currentTimeMillis()

                            while (source.read(buffer, 0, BUFFER_SIZE).also { len = it } >= 0) {
                                if (abort) break

                                out.write(buffer, 0, len)
                                progress += len

                                val time = System.currentTimeMillis()
                                if (time > oldSec + NOTIFICATION_INTERVAL) {
                                    info.currentSize = progress
                                    info.transferSpeed = ((progress - oldProgress) * 1000.0 / (time - oldSec)).toLong()
                                    downloadListener?.onFileDownloading(info, progress)

                                    oldProgress = progress
                                    oldSec = time
                                }
                            }
                            out.flush()
                        }
                    }
                }
                info.currentSize = progress
                break
            }

            if (abort) {
                onAbort(downloadFile)
                return false
            }

            if (info.size > 0 && progress != info.size) {
                // Truncated (or overlong) body without a transport error.
                // The partial file is kept when resumable, so a resume either
                // continues from progress or, if progress > size, restarts
                // cleanly via the offset check at the top.
                throw DownloadException("Downloaded size mismatch. expected:${info.size} actual:$progress\nat:${info.url}")
            }
            if (info.size <= 0) {
                info.size = progress
            }

            var downloadedFile: DocumentFile? = null

            if (downloadRequest.isScopedStorageMode) {
                downloadedFile = rootFile
            } else {
                if (!downloadFile.renameTo(info.name)) {
                    downloadedFile = rootFile.findFile(info.name)
                    if (downloadedFile == null)
                        throw DownloadException("Rename is failed. name:\"${info.name}\", download path:${rootFile.uri}, mimetype:${info.mimeType}, exists:${rootFile.findFile(info.name) != null}")
                }

                downloadedFile = downloadedFile ?: rootFile.findFile(info.name)
                if (downloadedFile == null) {
                    throw DownloadException("File not found. name:\"${info.name}\", download path:${rootFile.uri}")
                }
            }

            info.state = DownloadFileInfo.STATE_DOWNLOADED
            downloadListener?.onFileDownloaded(info, downloadedFile)
            return true

        } catch (e: IOException) {
            info.currentSize = progress
            if (abort) {
                // pause()/cancel()/abort() cancelled the call; the state they
                // set decides whether the partial file is kept.
                onAbort(downloadFile)
                return false
            }
            ErrorReport.printAndWriteLog(e)
            if (info.resumable) {
                info.state = DownloadFileInfo.STATE_UNKNOWN_ERROR or DownloadFileInfo.STATE_PAUSED
            } else {
                if (downloadFile.exists()) {
                    downloadFile.delete()
                }
                info.state = DownloadFileInfo.STATE_UNKNOWN_ERROR
            }
            if (e is DownloadException) {
                downloadListener?.onFileDownloadFailed(info, e.message)
            } else {
                downloadListener?.onFileDownloadFailed(info, null)
            }
        }
        return false
    }

    override fun cancel() {
        info.state = DownloadFileInfo.STATE_CANCELED
        abort = true
        call?.cancel()
    }

    override fun pause() {
        info.state = DownloadFileInfo.STATE_PAUSED
        abort = true
        call?.cancel()
    }

    override fun abort() {
        if (info.resumable) {
            info.state = DownloadFileInfo.STATE_UNKNOWN_ERROR or DownloadFileInfo.STATE_PAUSED
        } else {
            info.state = DownloadFileInfo.STATE_UNKNOWN_ERROR
        }
        abort = true
        call?.cancel()
    }

    private fun onAbort(downloadFile: DocumentFile) {
        // Keep the partial file when paused (or aborted while resumable) so
        // it can be resumed; delete it on cancel and on non-resumable abort.
        if (info.state == DownloadFileInfo.STATE_CANCELED ||
                info.state == DownloadFileInfo.STATE_UNKNOWN_ERROR) {
            if (downloadFile.exists()) {
                downloadFile.delete()
            }
        }
        downloadListener?.onFileDownloadAbort(info)
    }

    private class DownloadException(message: String) : IOException(message)

    companion object {
        private const val BUFFER_SIZE = 1024 * 2
        private const val NOTIFICATION_INTERVAL = 1000
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
    }
}
