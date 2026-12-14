@file:Suppress("NOTHING_TO_INLINE")

package org.jellyfin.mobile.utils.extensions

import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.add
import androidx.fragment.app.replace
import org.jellyfin.mobile.R

inline fun <reified T : Fragment> FragmentManager.addFragment(args: Bundle? = null) {
    beginTransaction().apply {
        add<T>(R.id.fragment_container, args = args)
        addToBackStack(null)
    }.commit()
}

/** TV build: like [addFragment], but a screen of the same type already shown is closed first. */
inline fun <reified T : Fragment> FragmentManager.addSingleFragment(args: Bundle? = null) {
    // An addition still waiting would otherwise be missed
    executePendingTransactions()
    if (findFragmentById(R.id.fragment_container) is T) popBackStackImmediate()
    addFragment<T>(args)
}

inline fun <reified T : Fragment> FragmentManager.replaceFragment(args: Bundle? = null) {
    beginTransaction().replace<T>(R.id.fragment_container, args = args).commit()
}
