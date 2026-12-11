package dev.imdeo.adb_tcpip.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class InterfaceCatalogTest {

    @Test fun `classify wlan is wifi`() =
        assertEquals(InterfaceType.WIFI, InterfaceCatalog.classify("wlan0"))

    @Test fun `classify eth is ethernet`() =
        assertEquals(InterfaceType.ETHERNET, InterfaceCatalog.classify("eth0"))

    @Test fun `classify rmnet and ccmni are mobile`() {
        assertEquals(InterfaceType.MOBILE, InterfaceCatalog.classify("rmnet_data0"))
        assertEquals(InterfaceType.MOBILE, InterfaceCatalog.classify("ccmni0"))
    }

    @Test fun `classify ap is hotspot`() =
        assertEquals(InterfaceType.HOTSPOT, InterfaceCatalog.classify("ap0"))

    @Test fun `classify unknown prefix is other`() =
        assertEquals(InterfaceType.OTHER, InterfaceCatalog.classify("dummy0"))

    @Test fun `loopback address is excluded`() {
        assertFalse(InterfaceCatalog.isUsableAddress(InetAddress.getByName("127.0.0.1")))
        assertNull(InterfaceCatalog.toInfo("wlan0", InetAddress.getByName("127.0.0.1")))
    }

    @Test fun `link local address is excluded`() =
        assertFalse(InterfaceCatalog.isUsableAddress(InetAddress.getByName("169.254.1.1")))

    @Test fun `ipv6 address is excluded`() =
        assertFalse(InterfaceCatalog.isUsableAddress(InetAddress.getByName("fe80::1")))

    @Test fun `private ipv4 address is usable`() {
        assertTrue(InterfaceCatalog.isUsableAddress(InetAddress.getByName("192.168.1.10")))
        val info = InterfaceCatalog.toInfo("wlan0", InetAddress.getByName("192.168.1.10"))
        assertEquals("192.168.1.10", info?.address)
        assertEquals(InterfaceType.WIFI, info?.type)
    }

    @Test fun `sort order is wifi ethernet mobile hotspot other`() {
        val infos = listOf(
            NetworkAddressInfo("10.0.0.4", "dummy0", InterfaceType.OTHER),
            NetworkAddressInfo("10.0.0.3", "ap0", InterfaceType.HOTSPOT),
            NetworkAddressInfo("10.0.0.2", "rmnet0", InterfaceType.MOBILE),
            NetworkAddressInfo("10.0.0.1", "eth0", InterfaceType.ETHERNET),
            NetworkAddressInfo("10.0.0.0", "wlan0", InterfaceType.WIFI),
        )
        assertEquals(
            listOf("wlan0", "eth0", "rmnet0", "ap0", "dummy0"),
            InterfaceCatalog.sort(infos).map { it.interfaceName },
        )
    }
}
