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

    @Test fun privatePolicyOnlyAddsExactWzzyHost() {
        // 公开源码导出副本不含 src/priv（私有网络配置只存在于私有仓库/私有源集），
        // 此时跳过私有与公开配置的比对，避免公开副本单测因文件不存在而红。
        org.junit.Assume.assumeTrue(
            "公开源码副本不含 src/priv，跳过私有网络配置比对",
            File("src/priv/res/xml/network_security_config.xml").exists(),
        )
        val school = URI(WZZY_BASE_URL)
        val extra = if (school.scheme == "http") setOf(school.host to "false") else emptySet()
        assertEquals(exceptions("main") + extra, exceptions("priv"))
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
