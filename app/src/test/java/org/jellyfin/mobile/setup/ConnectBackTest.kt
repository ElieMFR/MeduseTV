package org.jellyfin.mobile.setup

import android.app.Application
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.viewModelScope
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldNotBeSameInstanceAs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.jellyfin.mobile.MainViewModel
import org.jellyfin.mobile.ServerState
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.mobile.data.entity.ServerEntity
import org.jellyfin.mobile.ui.state.ServerSelectionMode
import org.jellyfin.mobile.utils.Constants
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** Retour sur l'écran d'adresse ouvert exprès : on revient au serveur enregistré au lieu de quitter l'appli. */
class ConnectBackTest {
    @AfterEach
    fun tearDown() = unmockkAll()

    private fun viewModel(saved: ServerEntity?): MainViewModel {
        mockkStatic("androidx.lifecycle.ViewModelKt")
        every { any<MainViewModel>().viewModelScope } returns CoroutineScope(Dispatchers.Unconfined)
        val controller = mockk<ApiClientController> { coEvery { loadSavedServer() } returns saved }
        return MainViewModel(mockk<Application>(), controller)
    }

    @Test
    fun `après Sélectionner un serveur, le serveur enregistré revient`() {
        val server = mockk<ServerEntity>()
        val viewModel = viewModel(server)
        viewModel.resetServer()

        viewModel.restoreServer() shouldBe true

        (viewModel.serverState.value as ServerState.Available).server shouldBe server
    }

    // « Utiliser un serveur différent » ouvre l'écran sans changer l'état : il faut un nouvel état pour recharger
    @Test
    fun `un état déjà disponible est renouvelé pour recharger la page`() {
        val viewModel = viewModel(mockk())
        val before = viewModel.serverState.value

        viewModel.restoreServer() shouldBe true

        viewModel.serverState.value shouldNotBeSameInstanceAs before
    }

    @Test
    fun `sans serveur enregistré, Retour quitte comme avant`() {
        val viewModel = viewModel(null)

        viewModel.restoreServer() shouldBe false

        viewModel.serverState.value shouldBe ServerState.Unset
    }

    // Un fragment sans son constructeur Android : seuls les champs lus par Retour sont remplis
    private fun fragment(viewModel: MainViewModel, error: Boolean): ConnectFragment {
        val type = Class.forName("sun.misc.Unsafe")
        val unsafe = type.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val fragment = type.getMethod("allocateInstance", Class::class.java)
            .invoke(unsafe, ConnectFragment::class.java) as ConnectFragment
        fun set(owner: Class<*>, name: String, value: Any) =
            owner.getDeclaredField(name).apply { isAccessible = true }.set(fragment, value)
        set(ConnectFragment::class.java, "mainViewModel\$delegate", lazyOf(viewModel))
        set(ConnectFragment::class.java, "serverSelectionMode\$delegate", mutableStateOf(ServerSelectionMode.ADDRESS))
        val arguments = mockk<Bundle> { every { getBoolean(Constants.FRAGMENT_CONNECT_EXTRA_ERROR) } returns error }
        set(Fragment::class.java, "mArguments", arguments)
        return fragment
    }

    @Test
    fun `Retour sur l'écran d'adresse recharge le serveur`() {
        val viewModel = mockk<MainViewModel> { every { restoreServer() } returns true }

        fragment(viewModel, error = false).onInterceptBackPressed() shouldBe true

        verify(exactly = 1) { viewModel.restoreServer() }
    }

    @Test
    fun `écran ouvert par une erreur, Retour ne recharge pas`() {
        val viewModel = mockk<MainViewModel> { every { restoreServer() } returns true }

        fragment(viewModel, error = true).onInterceptBackPressed() shouldBe false

        verify(exactly = 0) { viewModel.restoreServer() }
    }
}
