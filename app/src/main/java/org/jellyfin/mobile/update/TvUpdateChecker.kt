package org.jellyfin.mobile.update

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.R
import org.jellyfin.mobile.player.ui.PlayerFragment
import org.jellyfin.mobile.utils.AndroidVersion
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Version TV : vérifie la dernière release du dépôt GitHub où l'APK est publié
 * et propose de la télécharger et de l'installer.
 */
class TvUpdateChecker(private val activity: AppCompatActivity) {

    data class Release(
        val versionName: String,
        val versionCode: Int,
        val apkUrl: String,
        val apkSize: Long,
        val notes: String,
    )

    /**
     * @param userInitiated si vrai, indique aussi à l'utilisateur que l'appli est à jour ou que la vérification a échoué
     */
    fun check(userInitiated: Boolean = false) {
        // Un build debug (0.0.0-dev.1) se croit toujours périmé : pas de proposition automatique,
        // la vérification manuelle des réglages reste utilisable pour l'essayer
        if (BuildConfig.DEBUG && !userInitiated) return
        if (!startCheck(userInitiated)) return
        activity.lifecycleScope.launch {
            val release = try {
                // Hors de chez soi, un essai sur deux pouvait échouer sans rien dire : réessayer. Depuis les
                // réglages, un seul essai, pour répondre tout de suite
                retrying(if (userInitiated) emptyList() else RETRY_DELAYS_MS) {
                    withContext(Dispatchers.IO) { fetchLatestRelease() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Update check failed")
                if (userInitiated) toast(R.string.tv_update_check_failed)
                return@launch
            } finally {
                checking = false
                if (userInitiated) checkingByUser = false
            }
            when {
                release != null && release.versionCode > BuildConfig.VERSION_CODE -> offer(release, userInitiated)
                userInitiated -> toast(R.string.tv_update_up_to_date)
            }
        }
    }

    /** @return faux si la vérification ne doit pas partir : une autre tourne déjà */
    private fun startCheck(userInitiated: Boolean): Boolean {
        // Une seule vérification à la fois (démarrage puis retour au premier plan presque en même temps). Celle des
        // réglages passe quand même : une vérification automatique peut attendre son prochain essai
        if (checking && !userInitiated) return false
        if (userInitiated) {
            // La réponse n'est pas immédiate : le dire, et ignorer les appuis suivants tant qu'elle tourne
            if (checkingByUser) return false
            checkingByUser = true
            toast(R.string.tv_update_checking, Toast.LENGTH_SHORT)
        }
        checking = true
        return true
    }

    /**
     * La recherche a pu durer jusqu'à une vidéo : la proposition automatique ne s'ouvre pas par-dessus (la
     * prochaine ouverture de l'appli la refera), celle demandée dans les réglages reste affichée
     */
    internal fun offer(release: Release, userInitiated: Boolean) {
        val overVideo = !userInitiated && videoOnScreen(activity)
        if (!overVideo) showUpdateDialog(release)
    }

    private fun fetchLatestRelease(): Release? {
        // « latest » = dernière release publiée (brouillons et pré-versions ignorés)
        val json = httpGet("${BuildConfig.UPDATE_REPO_API}/releases/latest")
        val root = Json.parseToJsonElement(json).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val apk = root["assets"]?.jsonArray
            ?.map { it.jsonObject }
            ?.firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true }
            ?: return null
        val url = apk["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null
        // Une release qui renvoie ailleurs que sur le dépôt de l'appli est refusée
        check(isTrustedApkUrl(url, BuildConfig.UPDATE_REPO_API)) { "Adresse d'APK refusée : $url" }
        val versionName = tag.removePrefix("v")
        val versionCode = versionCodeOf(versionName)
        val latestNotes = notesForLanguage(root["body"]?.jsonPrimitive?.contentOrNull.orEmpty(), isFrench())
        return Release(
            versionName = versionName,
            versionCode = versionCode,
            apkUrl = url,
            apkSize = apk["size"]?.jsonPrimitive?.longOrNull ?: -1,
            notes = if (versionCode > BuildConfig.VERSION_CODE) fetchMissedNotes() ?: latestNotes else latestNotes,
        )
    }

    /** @return les notes des versions manquées, null si la liste ne peut pas être lue : la mise à jour reste proposée */
    private fun fetchMissedNotes(): String? = runCatching {
        val json = httpGet("${BuildConfig.UPDATE_REPO_API}/releases?per_page=$NOTES_LIMIT")
        missedNotes(json, BuildConfig.VERSION_CODE).ifEmpty { null }
    }.onFailure { Timber.w(it, "Release list unavailable") }.getOrNull()

    private fun showUpdateDialog(release: Release, startNow: Boolean = false) {
        // Une seule fenêtre à la fois : la vérification au retour au premier plan en retrouve une restée ouverte
        if (activity.isFinishing || dialogOpen) return
        dialogOpen = true
        showTvUpdateDialog(activity, release, this, startNow)
    }

    /** @return vrai s'il faut d'abord autoriser l'installation : l'écran d'autorisation est alors ouvert */
    internal fun askInstallPermission(release: Release): Boolean {
        if (!AndroidVersion.isAtLeastO || activity.packageManager.canRequestPackageInstalls()) return false
        // Android 8+ : l'utilisateur autorise une fois l'appli à installer des paquets,
        // la mise à jour reprend à son retour (voir resumePending)
        pendingRelease = release
        val message = allowInstallMessage {
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")),
            )
        }
        toast(message)
        return true
    }

    /** Télécharge l'APK de [release]. [onPercent] est appelée hors du fil principal. */
    internal suspend fun fetchApk(release: Release, onPercent: (Int) -> Unit): File =
        // Deux fenêtres ouvertes coup sur coup : un seul téléchargement à la fois
        downloadLock.withLock {
            withContext(Dispatchers.IO) {
                download(release.apkUrl, release.apkSize, { ensureActive() }, onPercent)
            }
        }

    /** Ouvre l'installeur du système sur l'APK téléchargé */
    internal fun install(file: File) {
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.update-provider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            // L'installeur a sa propre pile : lancé dans celle de l'appli, ses écrans restaient derrière elle et
            // ressortaient en la quittant. CLEAR_TASK, sinon Android ramène l'écran resté de la mise à jour
            // précédente (même adresse de fichier), qui se ferme aussitôt
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK,
            )
        }
        activity.startActivity(intent)
    }

    private fun download(url: String, expectedSize: Long, checkActive: () -> Unit, onPercent: (Int) -> Unit): File {
        val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach(File::delete)
        val file = File(dir, "update.apk")
        val connection = open(url)
        try {
            // Une page d'erreur ou une redirection non suivie ne doit pas devenir update.apk
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "HTTP ${connection.responseCode}" }
            val total = if (expectedSize > 0) expectedSize else connection.contentLength.toLong()
            connection.inputStream.use { input ->
                file.outputStream().use { copyWithProgress(input, it, total, checkActive, onPercent) }
            }
        } finally {
            connection.disconnect()
        }
        check(expectedSize < 0 || file.length() == expectedSize) { "APK incomplet : ${file.length()} / $expectedSize" }
        // Seule une version de cette appli est proposée à l'installeur (la signature est contrôlée par Android)
        val apkPackage = activity.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.packageName
        val expected = isExpectedPackage(apkPackage, activity.packageName, BuildConfig.DEBUG)
        check(expected) { "APK d'une autre appli : $apkPackage" }
        return file
    }

    internal fun httpGet(url: String): String {
        val connection = open(url)
        return try {
            // Un serveur en panne n'est pas « à jour » : la vérification échoue
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "HTTP ${connection.responseCode}" }
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = TIMEOUT_MS
        readTimeout = TIMEOUT_MS
        instanceFollowRedirects = true
        // Hors du cache HTTP des images (installé pour toute l'appli)
        useCaches = false
        setRequestProperty("Accept", "application/json, application/octet-stream")
    }

    private fun toast(message: Int, duration: Int = Toast.LENGTH_LONG) =
        Toast.makeText(activity, message, duration).show()

    companion object {
        private const val TIMEOUT_MS = 15_000
        private const val NOTES_LIMIT = 20

        /** Attentes avant les nouveaux essais d'une vérification automatique qui échoue */
        private val RETRY_DELAYS_MS = listOf(30_000L, 120_000L)

        /** Lance [block], puis de nouveau après chacune des [delaysMs] tant qu'il échoue. Le dernier échec est rendu */
        internal suspend fun <T> retrying(
            delaysMs: List<Long>,
            wait: suspend (Long) -> Unit = { delay(it) },
            block: suspend () -> T,
        ): T {
            for (delayMs in delaysMs) {
                try {
                    return block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Update check failed, retrying in %d ms", delayMs)
                    wait(delayMs)
                }
            }
            return block()
        }

        private val downloadLock = Mutex()

        /** Une vérification est en cours */
        private var checking = false

        /** Une vérification demandée dans les réglages est en cours */
        private var checkingByUser = false

        /** La fenêtre de mise à jour est à l'écran (remis à faux à sa fermeture) */
        internal var dialogOpen = false

        /** Mise à jour en attente de l'autorisation « applis inconnues » */
        private var pendingRelease: Release? = null

        /** Appelée par MainActivity.onResume : reprend la mise à jour une fois l'autorisation donnée */
        fun resumePending(activity: AppCompatActivity) {
            val release = pendingRelease ?: return
            if (AndroidVersion.isAtLeastO && !activity.packageManager.canRequestPackageInstalls()) return
            // Une vidéo à l'écran : la reprise attend le prochain retour dans l'appli
            if (videoOnScreen(activity)) return
            pendingRelease = null
            TvUpdateChecker(activity).showUpdateDialog(release, startNow = true)
        }

        private fun videoOnScreen(activity: AppCompatActivity) =
            activity.supportFragmentManager.findFragmentById(R.id.fragment_container) is PlayerFragment

        /** La mise à jour reprend seule au retour, sauf si la TV n'a pas l'écran d'autorisation */
        internal fun allowInstallMessage(openScreen: () -> Unit): Int = try {
            openScreen()
            R.string.tv_update_allow_install_resume
        } catch (e: ActivityNotFoundException) {
            Timber.e(e)
            R.string.tv_update_allow_install
        }

        /** Message d'un téléchargement raté : une TV sans place n'a pas un problème de connexion */
        internal fun downloadFailureMessage(error: Throwable): Int =
            if (generateSequence(error) { it.cause }.any { "ENOSPC" in it.message.orEmpty() }) {
                R.string.tv_update_no_space
            } else {
                R.string.tv_update_download_failed
            }

        /** Notes des releases publiées plus récentes que [installedCode], la plus récente en premier */
        fun missedNotes(releasesJson: String, installedCode: Int, french: Boolean = isFrench()): String {
            val missed = Json.parseToJsonElement(releasesJson).jsonArray
                .map { it.jsonObject }
                .filter { release ->
                    listOf("draft", "prerelease").none { release[it]?.jsonPrimitive?.contentOrNull == "true" }
                }
                .mapNotNull { release ->
                    val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val body = release["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    tag.removePrefix("v") to notesForLanguage(body, french).trim()
                }
                .filter { (version, _) -> versionCodeOf(version) > installedCode }
                .sortedByDescending { (version, _) -> versionCodeOf(version) }
            return missed.singleOrNull()?.second
                ?: missed.joinToString("\n\n") { (version, notes) -> "# Version $version\n\n$notes" }
        }

        /** Langue de la TV : le français, sinon l'anglais */
        private fun isFrench() = Locale.getDefault().language == Locale.FRENCH.language

        /** L'APK doit venir en https du même hôte que le dépôt des mises à jour */
        fun isTrustedApkUrl(apkUrl: String, repoApi: String): Boolean {
            val url = runCatching { URL(apkUrl) }.getOrNull() ?: return false
            val repo = URL(repoApi)
            if (!url.protocol.equals("https", ignoreCase = true)) return false
            if (!repo.host.equals("api.github.com", ignoreCase = true)) return url.host.equals(repo.host, ignoreCase = true)
            // GitHub sert les fichiers depuis github.com : n'accepter que les releases de notre dépôt
            val releases = repo.path.removePrefix("/repos") + "/releases/download/"
            return url.host.equals("github.com", ignoreCase = true) &&
                url.path.startsWith(releases, ignoreCase = true) && ".." !in url.path
        }

        /** La version de débogage (suffixe « .debug ») télécharge l'APK publié, qui porte le nom sans suffixe */
        fun isExpectedPackage(apkPackage: String?, appPackage: String, debug: Boolean): Boolean =
            apkPackage == appPackage || (debug && apkPackage == appPackage.removeSuffix(".debug"))

        /**
         * Même calcul que tvVersionCode() dans app/build.gradle.kts, qui doit rester identique :
         * 2.7.4 -> 2070400, 2.7.4.3 -> 2070403 (verrouillé par TvUpdateCheckerTest)
         */
        @Suppress("MagicNumber")
        fun versionCodeOf(versionName: String): Int {
            val parts = versionName.split('.').map { it.toIntOrNull() ?: 0 }
            val (major, minor, patch, build) = (parts + listOf(0, 0, 0, 0)).take(4)
            return major * 1_000_000 + minor * 10_000 + patch * 100 + build.coerceIn(0, 99)
        }
    }
}
