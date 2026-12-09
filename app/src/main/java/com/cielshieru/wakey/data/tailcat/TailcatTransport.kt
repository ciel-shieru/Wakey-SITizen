package com.cielshieru.wakey.data.tailcat

import com.cielshieru.wakey.domain.port.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import tailcatbridge.Tailcatbridge
import java.io.IOException
import java.time.Duration
import java.time.Instant

/** Serialize access to the phone key while allowing sync between pairing polls. */
class TailcatTransport constructor(private val store: TailcatStore, private val clock: Clock) {
    private val mutex = Mutex()
    private val pairingMutex = Mutex()
    private data class Response(val code: Int, val body: String)
    private class InvalidResponse : IOException("Invalid Tailcat response")
    private class PairingExpired : IOException("Pairing code expired")

    private suspend fun call(identity: String, address: String, port: Int, method: String, path: String, token: String, body: String = ""): Response {
        check(store.active()) { "Tailcat is disabled" }
        val raw = withContext(Dispatchers.IO) {
            try {
                Tailcatbridge.request(identity, address, port.toLong(), method, path, token, body)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                throw IOException("Tailcat request failed", error)
            }
        }
        val split = raw.indexOf('\n')
        if (split < 0) throw InvalidResponse()
        val code = raw.substring(0, split).toIntOrNull() ?: throw InvalidResponse()
        return Response(code, raw.substring(split + 1))
    }

    suspend fun selected(): Boolean = store.selected()

    suspend fun request(method: String, path: String): String = mutex.withLock {
        check(store.active()) { "Tailcat is disabled" }
        val pairing = store.pairing() ?: throw IOException("Pair Tailcat before connecting")
        val identity = store.identityOrCreate { throw IOException("Tailcat identity is unavailable") }
        val result = call(identity, pairing.address, pairing.port, method, path, pairing.token)
        if (result.code !in 200..299) throw IOException("Tailcat request failed with HTTP ${result.code}")
        result.body
    }

    suspend fun pair(qr: String, onRequest: (String) -> Unit) {
        check(pairingMutex.tryLock()) { "A pairing attempt is already in progress" }
        try {
            check(store.active()) { "Tailcat is disabled" }
        if (!qr.startsWith("sit-ics-pair:v1:")) throw IOException("Invalid pairing code")
        val invitation = try { JSONObject(qr.removePrefix("sit-ics-pair:v1:")) } catch (_: Exception) { throw IOException("Invalid pairing code") }
        if (invitation.optInt("version") != 1) throw IOException("Unsupported pairing code")
        val expiry = try { Instant.parse(invitation.getString("expires")) } catch (_: Exception) { throw IOException("Invalid pairing expiry") }
        val remaining = Duration.between(clock.now(), expiry)
        if (remaining.isNegative || remaining.isZero || remaining > Duration.ofMinutes(5)) throw IOException("Pairing code has expired or is invalid")
        val address = Tailcatbridge.sanitizeAddress(invitation.optString("address"))
        val port = invitation.optInt("port")
        val token = invitation.optString("token")
        if (port !in 1..65535 || token.isBlank()) throw IOException("Invalid pairing code")
        val (identity, start) = mutex.withLock {
            check(store.active()) { "Tailcat is disabled" }
            if (!clock.now().isBefore(expiry)) throw PairingExpired()
            val identity = store.identityOrCreate { Tailcatbridge.newIdentity() }
            identity to call(identity, address, port, "POST", "/request", "", JSONObject().put("token", token).toString())
        }
        if (start.code != 200) throw IOException("Pairing request was rejected")
        val response = try { JSONObject(start.body) } catch (_: Exception) { throw IOException("Invalid pairing response") }
        val requestId = response.optString("request_id")
        val finishToken = response.optString("finish_token")
        if (!requestId.matches(Regex("[A-Za-z0-9_-]{1,128}")) || finishToken.isBlank()) throw IOException("Invalid pairing response")
        onRequest(requestId)
        while (clock.now().isBefore(expiry)) {
            delay(2_000)
            if (!clock.now().isBefore(expiry)) break
            val finish = JSONObject().put("request_id", requestId).put("token", finishToken).toString()
            val result = try {
                mutex.withLock {
                    if (!clock.now().isBefore(expiry)) throw PairingExpired()
                    call(identity, address, port, "POST", "/finish", "", finish)
                }
            } catch (error: InvalidResponse) {
                throw error
            } catch (error: PairingExpired) {
                throw error
            } catch (_: IOException) {
                continue
            }
            when (result.code) {
                409 -> if (isPendingPairing(result.code, clock.now(), expiry)) continue else throw PairingExpired()
                200 -> {
                    val approved = try { JSONObject(result.body) } catch (_: Exception) { throw IOException("Invalid approval response") }
                    val server = Tailcatbridge.sanitizeAddress(approved.optString("address"))
                    val serverPort = approved.optInt("port")
                    val credential = approved.optString("bearer")
                    if (serverPort !in 1..65535 || credential.isBlank() || Tailcatbridge.peerKey(server) == Tailcatbridge.peerKey(address)) throw IOException("Invalid approval response")
                    mutex.withLock {
                        check(store.active()) { "Tailcat is disabled" }
                        check(clock.now().isBefore(expiry)) { "Pairing code expired" }
                        store.savePairing(TailcatStore.Pairing(server, serverPort, credential))
                    }
                    return
                }
                403 -> throw IOException("Pairing was denied")
                410 -> throw IOException("Pairing code expired")
                else -> throw IOException("Pairing failed")
            }
        }
        throw IOException("Pairing code expired")
        } finally {
            pairingMutex.unlock()
        }
    }
}

internal fun isPendingPairing(code: Int, now: Instant, expiry: Instant): Boolean =
    code == 409 && now.isBefore(expiry)
