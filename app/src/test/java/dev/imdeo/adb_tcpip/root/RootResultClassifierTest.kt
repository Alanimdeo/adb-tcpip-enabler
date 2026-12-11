package dev.imdeo.adb_tcpip.root

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class RootResultClassifierTest {

    @Test fun `uid=0 output is granted`() {
        val result = ShellResult(exitCode = 0, stdout = "uid=0(root) gid=0(root) groups=0(root)\n")
        assertEquals(RootStatus.GRANTED, RootResultClassifier.classify(result))
    }

    @Test fun `non-zero exit with denied phrase is denied`() {
        val result = ShellResult(exitCode = 1, stderr = "Permission denied\n")
        assertEquals(RootStatus.DENIED, RootResultClassifier.classify(result))
    }

    @Test fun `non-zero exit without phrase is denied`() {
        val result = ShellResult(exitCode = 1, stderr = "su: not authorized\n")
        assertEquals(RootStatus.DENIED, RootResultClassifier.classify(result))
    }

    @Test fun `missing su IOException is unavailable`() {
        val result = ShellResult(exitCode = null, ioError = IOException("Cannot run program \"su\""))
        assertEquals(RootStatus.UNAVAILABLE, RootResultClassifier.classify(result))
    }

    @Test fun `timeout is timeout even with output`() {
        val result = ShellResult(exitCode = null, stdout = "uid=0", timedOut = true)
        assertEquals(RootStatus.TIMEOUT, RootResultClassifier.classify(result))
    }

    @Test fun `exit zero without uid=0 is denied`() {
        val result = ShellResult(exitCode = 0, stdout = "uid=1000(shell)\n")
        assertEquals(RootStatus.DENIED, RootResultClassifier.classify(result))
    }
}
