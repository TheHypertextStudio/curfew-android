package studio.hypertext.curfew.callback

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.persistence.CallbackDefinitionDao
import studio.hypertext.curfew.persistence.CallbackDefinitionEntity
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.protocols.CallbackDefinition
import studio.hypertext.curfew.protocols.CallbackPollPolicy
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.SecretStore
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.encoding.Base64
import kotlin.uuid.Uuid

/**
 * Persists verifier configuration in Room and stores its shared secret separately in secure
 * storage. Reads return a definition only when both the metadata and the secret are present.
 */
@Singleton
class CallbackConfigurationRepository
    @Inject
    constructor(
        private val dao: CallbackDefinitionDao,
        private val secrets: SecretStore,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) {
        constructor(context: Context) : this(
            dao = CurfewDatabase.open(context).callbackDefinitionDao(),
            secrets = AndroidKeystoreSecretStore(context),
            ioDispatcher = Dispatchers.IO,
        )

        suspend fun save(
            displayLabel: String,
            endpoint: String,
            actionUrl: String?,
            callbackId: String = Uuid.random().toString(),
        ): CallbackDefinition =
            withContext(ioDispatcher) {
                require(displayLabel.isNotBlank())
                val endpointUri = java.net.URI(endpoint)
                require(endpointUri.scheme == "https" && endpointUri.host != null)
                actionUrl?.takeIf(String::isNotBlank)?.let { java.net.URI(it) }
                val secret = ByteArray(32).also(SecureRandom()::nextBytes)
                secrets.put(secretIdentifier(callbackId), secret)
                val entity =
                    CallbackDefinitionEntity(
                        callbackId = callbackId,
                        displayLabel = displayLabel,
                        endpoint = endpoint,
                        actionUrl = actionUrl?.takeIf(String::isNotBlank),
                        intervalSeconds = 15,
                        requestTimeoutSeconds = 5,
                        maximumBackoffSeconds = 60,
                    )
                dao.upsert(entity)
                entity.toProtocol(secret)
            }

        suspend fun find(callbackId: String): CallbackDefinition? =
            withContext(ioDispatcher) {
                val entity = dao.find(callbackId) ?: return@withContext null
                val secret = secrets.get(secretIdentifier(callbackId)) ?: return@withContext null
                entity.toProtocol(secret)
            }

        suspend fun delete(callbackId: String) =
            withContext(ioDispatcher) {
                dao.delete(callbackId)
                secrets.delete(secretIdentifier(callbackId))
            }

        private fun CallbackDefinitionEntity.toProtocol(secret: ByteArray) =
            CallbackDefinition(
                actionUrl = actionUrl,
                callbackId = callbackId,
                displayLabel = displayLabel,
                endpoint = endpoint,
                pollPolicy =
                    CallbackPollPolicy(
                        intervalSeconds = intervalSeconds,
                        maximumBackoffSeconds = maximumBackoffSeconds,
                        requestTimeoutSeconds = requestTimeoutSeconds,
                    ),
                secret = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(secret),
            )

        private fun secretIdentifier(callbackId: String) = "callback:$callbackId"
    }
