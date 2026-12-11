package dev.imdeo.adb_tcpip.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningPortsTest {

    private val ssOutput = """
        State    Recv-Q   Send-Q     Local Address:Port     Peer Address:Port
        LISTEN   0        4096             *:5555               *:*
        LISTEN   0        4096       127.0.0.1:5037             *:*
        LISTEN   0        4096          [::]:15555              [::]:*
    """.trimIndent()

    private val netstatOutput = """
        Active Internet connections (only servers)
        Proto Recv-Q Send-Q Local Address           Foreign Address         State
        tcp        0      0 0.0.0.0:5555            0.0.0.0:*               LISTEN
        tcp        0      0 127.0.0.1:5037          0.0.0.0:*               LISTEN
    """.trimIndent()

    @Test fun `ss wildcard listening matches`() =
        assertTrue(ListeningPorts.isListening(ssOutput, 5555))

    @Test fun `ss 15555 does not match 5555`() {
        val only15555 = """
            State    Recv-Q   Send-Q     Local Address:Port     Peer Address:Port
            LISTEN   0        4096          [::]:15555              [::]:*
        """.trimIndent()
        assertFalse(ListeningPorts.isListening(only15555, 5555))
        assertTrue(ListeningPorts.isListening(only15555, 15555))
    }

    @Test fun `netstat listening matches`() =
        assertTrue(ListeningPorts.isListening(netstatOutput, 5555))

    @Test fun `unlistened port does not match`() =
        assertFalse(ListeningPorts.isListening(ssOutput, 9999))

    @Test fun `peer port does not count as listening`() {
        val peerOnly = """
            State    Recv-Q   Send-Q     Local Address:Port     Peer Address:Port
            ESTAB    0        0        192.168.1.10:5037     192.168.1.2:5555
        """.trimIndent()
        assertFalse(ListeningPorts.isListening(peerOnly, 5555))
    }

    @Test fun `empty output does not match`() =
        assertFalse(ListeningPorts.isListening("", 5555))
}
