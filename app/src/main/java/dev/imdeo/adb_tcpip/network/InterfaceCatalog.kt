package dev.imdeo.adb_tcpip.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** 네트워크 인터페이스 종류. [priority]가 낮을수록 정렬 우선순위가 높다 (§5: Wi-Fi > 이더넷 > 모바일 > 핫스팟 > 기타). */
enum class InterfaceType(val label: String, val priority: Int) {
    WIFI("Wi-Fi", 0),
    ETHERNET("이더넷", 1),
    MOBILE("모바일", 2),
    HOTSPOT("핫스팟", 3),
    OTHER("기타", 4),
}

/** 접속 안내에 표시할 IPv4 주소 1건. */
data class NetworkAddressInfo(
    val address: String,
    val interfaceName: String,
    val type: InterfaceType,
) {
    val typeLabel: String get() = type.label
}

/**
 * 기기의 네트워크 인터페이스를 열거해 접속 안내용 IPv4 목록을 만든다 (§5).
 *
 * adbd는 전체 인터페이스에 바인딩되므로 이 목록은 특정 인터페이스를 여는 용도가 아니라
 * 호스트가 접속할 대상 주소를 알려주는 용도다.
 */
object InterfaceCatalog {

    /** 인터페이스 이름 접두사로 종류를 판정한다. 순수 함수라 JVM 단위테스트가 가능하다. */
    fun classify(interfaceName: String): InterfaceType {
        val name = interfaceName.lowercase()
        return when {
            name.startsWith("wlan") -> InterfaceType.WIFI
            name.startsWith("eth") -> InterfaceType.ETHERNET
            name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("wwan") -> InterfaceType.MOBILE
            name.startsWith("ap") || name.startsWith("swlan") || name.contains("hotspot") -> InterfaceType.HOTSPOT
            else -> InterfaceType.OTHER
        }
    }

    /** 접속 안내에 쓸 주소인지 판정한다: IPv4, non-loopback, non-link-local. */
    fun isUsableAddress(address: InetAddress): Boolean =
        address is Inet4Address &&
            !address.isLoopbackAddress &&
            !address.isLinkLocalAddress &&
            !address.isAnyLocalAddress

    /** 주소 1건을 [NetworkAddressInfo]로 변환한다. 쓸 수 없는 주소면 null. */
    fun toInfo(interfaceName: String, address: InetAddress): NetworkAddressInfo? {
        if (!isUsableAddress(address)) return null
        return NetworkAddressInfo(
            address = address.hostAddress ?: return null,
            interfaceName = interfaceName,
            type = classify(interfaceName),
        )
    }

    /** 종류 우선순위 → 인터페이스 이름 → 주소 순으로 정렬한다. */
    fun sort(infos: List<NetworkAddressInfo>): List<NetworkAddressInfo> =
        infos.sortedWith(
            compareBy<NetworkAddressInfo> { it.type.priority }
                .thenBy { it.interfaceName }
                .thenBy { it.address },
        )

    /**
     * up 상태의 non-loopback 인터페이스에서 쓸 수 있는 IPv4 주소를 모두 수집한다.
     *
     * 열거는 JNI 호출로 블로킹될 수 있어 IO 디스패처에서 수행하고,
     * `SocketException` 등 열거 실패는 부분 결과/빈 목록으로 흡수한다 (앱이 비정상 종료하지 않음).
     */
    suspend fun catalog(): List<NetworkAddressInfo> = withContext(Dispatchers.IO) {
        val infos = mutableListOf<NetworkAddressInfo>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@withContext emptyList()
            for (networkInterface in interfaces) {
                if (!networkInterface.isUp || networkInterface.isLoopback) continue
                for (address in networkInterface.inetAddresses) {
                    toInfo(networkInterface.name, address)?.let { infos.add(it) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // SecurityException, SocketException 등: 수집된 결과만 반환한다.
        }
        sort(infos)
    }
}
