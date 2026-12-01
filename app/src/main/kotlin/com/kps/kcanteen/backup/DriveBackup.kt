package com.kps.kcanteen.backup

import android.content.Context
import java.io.File

/**
 * FR-8.2 — Google Drive, as an interface only in phase 1.
 *
 * Shipping the real thing needs a Google Cloud OAuth client tied to the
 * release signing certificate, which does not exist yet. Everything that
 * calls backup goes through here, so dropping in a real implementation later
 * touches no screen.
 */
interface DriveBackup {

    sealed class Result {
        data class Ok(val remoteName: String) : Result()
        data class Failed(val message: String) : Result()
        /** No Google account connected yet — the UI offers to connect. */
        object NotConnected : Result()
    }

    val connected: Boolean
    val accountLabel: String

    suspend fun upload(context: Context, file: File): Result
    suspend fun latest(context: Context): Result
    suspend fun download(context: Context, remoteName: String, target: File): Result

    companion object {
        @Volatile
        var instance: DriveBackup = Unconfigured

        private object Unconfigured : DriveBackup {
            override val connected = false
            override val accountLabel = ""
            override suspend fun upload(context: Context, file: File) = Result.NotConnected
            override suspend fun latest(context: Context) = Result.NotConnected
            override suspend fun download(context: Context, remoteName: String, target: File) =
                Result.NotConnected
        }
    }
}
