package com.asnidev.sysreadoutmonitor.monitor

import org.junit.Assert.assertEquals
import org.junit.Test

class DirectShellTest {

    @Test fun scriptMergesStderrIntoStdout() {
        assertEquals("exec 2>&1\nls /proc", directScript("ls /proc"))
    }

    /** The script runs the same way under the host's sh as under Android's. */
    @Test fun scriptKeepsBothStreamsAndQuoting() {
        val script = directScript("echo out; echo 'it'\\''s err' >&2")
        val process = ProcessBuilder("sh", "-c", script).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        assertEquals("out\nit's err\n", output)
    }
}
