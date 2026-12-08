package studio.hypertext.curfew.config

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class ProductionServicesTest {
    @Test
    fun `HTTPS proof and websocket authorities match the same production service`() {
        assertTrue(
            ProductionServices.isSyncRequest(URI("${ProductionServices.SYNC_ORIGIN}/sync/socket?campaignId=one")),
        )
        assertTrue(
            ProductionServices.isSyncSocket(URI("${ProductionServices.SYNC_SOCKET_ORIGIN}/sync/socket?campaignId=one")),
        )
        listOf(
            ProductionServices.OAUTH_CLIENT_CACHE_KEY,
            ProductionServices.ACCESS_TOKEN_KEY,
            ProductionServices.REFRESH_TOKEN_KEY,
            ProductionServices.ROOT_KEY,
            ProductionServices.PENDING_RECOVERY_KEY,
        ).forEach { key -> assertTrue(key, key.endsWith(ProductionServices.ACCOUNT_ORIGIN)) }
    }

    @Test
    fun `websocket transport rejects credentials ports fragments and lookalikes`() {
        val syncHost = URI(ProductionServices.SYNC_ORIGIN).host
        listOf(
            "wss://curfew-sync.hypertext.studio/sync/socket",
            "wss://user@$syncHost/sync/socket",
            "wss://$syncHost:444/sync/socket",
            "wss://$syncHost.attacker.example/sync/socket",
            "wss://$syncHost/sync/socket#unexpected",
            "ws://$syncHost/sync/socket",
        ).forEach { endpoint -> assertFalse(endpoint, ProductionServices.isSyncSocket(URI(endpoint))) }
    }
}
