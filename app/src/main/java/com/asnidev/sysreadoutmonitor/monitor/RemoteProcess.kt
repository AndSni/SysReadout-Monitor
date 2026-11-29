package com.asnidev.sysreadoutmonitor.monitor

import android.os.ParcelFileDescriptor
import moe.shizuku.server.IRemoteProcess
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/**
 * A [Process] that Shizuku's server started, as the shell user (root with Sui).
 * Used by [DirectShell] when Shizuku can't start the helper. stderr is not passed
 * back: the scripts merge it into stdout themselves (see [directScript]).
 */
class RemoteProcess private constructor(
    private val remote: IRemoteProcess,
    private val stdin: OutputStream,
    private val stdout: InputStream,
) : Process() {

    override fun getOutputStream(): OutputStream = stdin

    override fun getInputStream(): InputStream = stdout

    override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))

    override fun waitFor(): Int = remote.waitFor()

    override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = remote.waitForTimeout(timeout, unit.name)

    override fun exitValue(): Int = remote.exitValue()

    override fun isAlive(): Boolean = remote.alive()

    override fun destroy() {
        runCatching { remote.destroy() }
        runCatching { stdin.close() }
        runCatching { stdout.close() }
    }

    companion object {
        /** Starts [argv] through Shizuku; throws [IOException] when Shizuku is gone or refuses. */
        fun start(vararg argv: String): RemoteProcess {
            val shizuku = Shizuku.getBinder()?.let(IShizukuService.Stub::asInterface)
                ?: throw IOException("Shizuku isn't running")
            val remote = try {
                shizuku.newProcess(arrayOf(*argv), null, null)
            } catch (e: Exception) { // RemoteException, SecurityException when the permission is gone
                throw IOException("Shizuku refused to start a process", e)
            } ?: throw IOException("Shizuku returned no process")
            var stdinPipe: ParcelFileDescriptor? = null
            var stdoutPipe: ParcelFileDescriptor? = null
            return try {
                stdinPipe = remote.outputStream
                stdoutPipe = remote.inputStream
                // Nothing reads stderr: the scripts send it to stdout.
                runCatching { remote.errorStream?.close() }
                RemoteProcess(
                    remote,
                    ParcelFileDescriptor.AutoCloseOutputStream(stdinPipe),
                    ParcelFileDescriptor.AutoCloseInputStream(stdoutPipe),
                )
            } catch (e: Exception) {
                runCatching { stdinPipe?.close() }
                runCatching { stdoutPipe?.close() }
                runCatching { remote.destroy() }
                throw IOException("no pipes from Shizuku", e)
            }
        }
    }
}
