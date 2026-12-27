package org.jellyfin.mobile.player.ui

import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.jellyfin.mobile.R
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpMethod
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.userApi
import timber.log.Timber
import java.time.DateTimeException

private const val REFRESH_INTERVAL_MS = 5 * 60_000L
private const val MAX_SHOWN_COUNT = 9
private const val BULK_SIZE = 500

/** Texte à côté de la cloche : vide sans nouveauté, null quand la cloche ne doit pas s'afficher (plugin absent). */
fun bellText(count: Int?): String? = when {
    count == null -> null
    count <= 0 -> ""
    count > MAX_SHOWN_COUNT -> "$MAX_SHOWN_COUNT+"
    else -> count.toString()
}

/** Les actions du panneau de la cloche web. */
internal sealed interface NotificationAction {
    data class MarkRead(val ids: List<String>) : NotificationAction
    data class Dismiss(val ids: List<String>) : NotificationAction
    data object ClearAll : NotificationAction

    /** [ids] : les titres de l'onglet [filter], favoris compris. */
    data class ClearCategory(val ids: List<String>, val filter: String) : NotificationAction
}

internal data class NotifyRequest(
    val path: String,
    val pathParameters: Map<String, String> = emptyMap(),
    val query: Map<String, String> = emptyMap(),
    val ids: List<String>? = null,
    /** Son échec ne remet rien à l'écran : les titres sont déjà retirés (comme client.js). */
    val optional: Boolean = false,
)

/** Les mêmes routes que client.js. */
internal fun notifyRequests(action: NotificationAction, userId: String): List<NotifyRequest> {
    val user = mapOf("userId" to userId)
    fun bulk(ids: List<String>) = ids.chunked(BULK_SIZE).map {
        NotifyRequest("/NotifySync/BulkDismiss/{userId}", pathParameters = user, ids = it)
    }
    return when (action) {
        is NotificationAction.MarkRead -> listOf(NotifyRequest("/NotifySync/MarkRead", query = user, ids = action.ids))
        is NotificationAction.Dismiss -> action.ids.singleOrNull()?.let { id ->
            listOf(NotifyRequest("/NotifySync/Dismiss/{userId}/{itemId}", pathParameters = user + ("itemId" to id)))
        } ?: bulk(action.ids)
        NotificationAction.ClearAll -> listOf(NotifyRequest("/NotifySync/Clear/{userId}", pathParameters = user))
        is NotificationAction.ClearCategory -> {
            val tab = if (action.filter == FILTER_FAVORITES) "favorites" to "true" else "category" to action.filter
            bulk(action.ids) + NotifyRequest(
                "/NotifySync/ClearCategory/{userId}",
                pathParameters = user,
                query = mapOf(tab),
                optional = true,
            )
        }
    }
}

/** Le corps attendu par le plugin : un tableau d'identifiants. */
internal fun idsBody(ids: List<String>) = JsonArray(ids.map(::JsonPrimitive))

private suspend fun ApiClient.currentUserId(): String = userApi.getCurrentUser().content.id.toString()

/** Nouveautés de l'utilisateur connecté, null sans le plugin ou en cas d'erreur. Ne marque rien comme vu. */
internal suspend fun ApiClient.notifications(): List<Notification>? = try {
    withContext(Dispatchers.IO) {
        val userId = currentUserId()
        val response = request(pathTemplate = "/NotifySync/Data", queryParameters = mapOf("userId" to userId))
        parseNotifications(response.body.decodeToString()).onEach { it.createdMs }
    }
} catch (e: ApiClientException) {
    Timber.d(e, "NotifySync notifications unavailable")
    null
} catch (e: IllegalArgumentException) {
    // SerializationException : réponse qui n'est pas la liste attendue
    Timber.w(e, "Unreadable NotifySync notifications")
    null
} catch (e: DateTimeException) {
    Timber.w(e, "Unreadable NotifySync notification date")
    null
}

/** False quand le serveur refuse ou ne répond pas. */
internal suspend fun ApiClient.send(action: NotificationAction): Boolean = try {
    withContext(Dispatchers.IO) {
        notifyRequests(action, currentUserId()).forEach { call ->
            try {
                request(
                    method = HttpMethod.POST,
                    pathTemplate = call.path,
                    pathParameters = call.pathParameters,
                    queryParameters = call.query,
                    requestBody = call.ids?.let(::idsBody),
                )
            } catch (e: ApiClientException) {
                if (!call.optional) throw e
                Timber.w(e, "NotifySync tab not cleared")
            }
        }
    }
    true
} catch (e: ApiClientException) {
    Timber.w(e, "NotifySync action failed")
    false
}

/** TV build: cloche à côté du titre, affichée avec lui, OK ouvre la liste des nouveautés. */
class PlayerBell(
    private val view: View,
    private val badge: TextView,
    private val scope: CoroutineScope,
    private val load: suspend () -> Int?,
) {
    private var lastRequestMs: Long? = null

    /** À appeler quand le titre apparaît : le serveur n'est redemandé que toutes les 5 minutes. */
    fun refresh(elapsedMs: Long) {
        if (lastRequestMs?.let { elapsedMs - it < REFRESH_INTERVAL_MS } == true) return
        lastRequestMs = elapsedMs
        scope.launch { show(load()) }
    }

    /** Le compte connu par la liste ouverte, sans redemander au serveur. */
    fun show(count: Int?) {
        val text = bellText(count)
        // La cloche qui tient la sélection ne disparaît pas sur une erreur passagère
        view.isVisible = text != null || view.hasFocus()
        if (count == null || text == null) return
        badge.text = text
        badge.isVisible = text.isNotEmpty()
        view.contentDescription = view.resources.getQuantityString(R.plurals.player_bell_description, count, count)
    }
}
