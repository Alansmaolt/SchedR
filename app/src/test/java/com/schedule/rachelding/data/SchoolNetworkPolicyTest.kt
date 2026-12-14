package com.schedule.rachelding.data

import com.schedule.rachelding.data.local.WZZY_BASE_URL
import java.io.File
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class SchoolNetworkPolicyTest {
    private fun exceptions(source: String): Set<Pair<String, String>> {
        val path = File("src/$source/res/xml/network_security_config.xml")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(path)
        val base = doc.getElementsByTagName("base-config")
        for (i in 0 until base.length) {
            assertNotEquals("true", (base.item(i) as Element).getAttribute("cleartextTrafficPermitted"))
        }
        val hosts = doc.getElementsByTagName("domain")
        return (0 until hosts.length).mapNotNull { index ->
            val host = hosts.item(index) as Element
            val group = host.parentNode as Element
            if (group.getAttribute("cleartextTrafficPermitted") == "true") {
                host.textContent.trim() to host.getAttribute("includeSubdomains")
            } else null
        }.toSet()
    }

    @Test fun schoolHttpExceptionOnlyCoversExactHost() {
        val school = URI(WZZY_BASE_URL)
        val hosts = exceptions("main")
        val expected = if (school.scheme == "http") setOf(school.host to "false") else emptySet()
        assertEquals(expected, hosts.filter { it.first == school.host }.toSet())
    }

    @Test fun schoolClientRejectsChangesToHostPortOrProtocol() {
        val http = SchoolHttp(WZZY_BASE_URL)
        val endpoint = URI(WZZY_BASE_URL)
        assertEquals(endpoint.host, http.resolve(WZZY_BASE_URL).host)
        for (other in listOf("http://example.org/", "http://" + endpoint.host + ":806/", "https://" + endpoint.authority)) {
            assertTrue(runCatching { http.resolve(other) }.isFailure)
        }
    }
}
