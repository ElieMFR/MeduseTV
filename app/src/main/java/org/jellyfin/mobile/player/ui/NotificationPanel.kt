package org.jellyfin.mobile.player.ui

import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.target
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.mobile.R
import java.time.ZoneId
import java.util.Date
import java.util.Locale

private const val MAX_HEIGHT_PERCENT = 80
private const val CROSS_ALPHA = 0.8f

// Sur le web, les étiquettes de la grande image sont un peu plus grandes que celles de la liste
private const val HERO_BADGE_SP = 7.5f

/** Ce que le panneau demande au lecteur. */
internal class NotificationPanelHost(
    val load: suspend () -> List<Notification>?,
    val send: suspend (NotificationAction) -> Boolean,
    val serverUrl: () -> String,
    val onCount: (Int) -> Unit,
    val onOpen: (String) -> Unit,
    val onDismiss: () -> Unit,
)

/** Où remettre la sélection après un dessin. */
private sealed interface PanelFocus {
    data class Card(val index: Int) : PanelFocus
    data class Tab(val filter: String) : PanelFocus
}

/** TV build: le panneau de la cloche NotifySync par-dessus la vidéo, en haut à droite. */
@Suppress("TooManyFunctions")
internal class NotificationPanel(
    private val scope: CoroutineScope,
    private val imageLoader: ImageLoader,
    private val host: NotificationPanelHost,
) {
    private var window: PopupWindow? = null
    private var content: ViewGroup? = null
    private var loading: Job? = null
    private var removal: Job? = null
    private var room = 0
    private var items: List<Notification> = emptyList()
    private var filter = FILTER_ALL

    /** Marqués lus depuis l'ouverture : leur « NOUVEAU » reste tant que le panneau est à l'écran. */
    private val seen = mutableSetOf<String>()

    val isShowing: Boolean get() = window?.isShowing == true

    fun show(anchor: View) {
        dismiss()
        items = emptyList()
        filter = FILTER_ALL
        seen.clear()

        val context = anchor.context
        val resources = context.resources
        val view = LayoutInflater.from(context).inflate(R.layout.player_notifications, null) as ViewGroup
        val width = resources.getDimensionPixelSize(R.dimen.player_notification_width)
        val location = IntArray(2).also(anchor::getLocationInWindow)
        val top = location[1] + anchor.height + resources.getDimensionPixelSize(R.dimen.player_bubble_gap)
        val margin = resources.getDimensionPixelSize(R.dimen.player_safe_margin)
        val free = anchor.rootView.height - top - resources.getDimensionPixelSize(R.dimen.player_notification_bottom_margin)
        // Comme sur le web : jamais plus de 80 % de l'écran
        room = minOf(free, anchor.rootView.height * MAX_HEIGHT_PERCENT / 100)
        view.clipToOutline = true
        content = view

        val popup = PopupWindow(context)
        popup.contentView = view
        popup.width = width
        popup.height = room
        popup.isFocusable = true
        popup.setBackgroundDrawable(ColorDrawable(0))
        popup.setOnDismissListener {
            // Une action envoyée va à son terme, seul le chargement n'a plus d'écran
            if (items.isEmpty()) loading?.cancel()
            content = null
            host.onDismiss()
        }
        message(R.string.player_notifications_loading)
        popup.showAtLocation(anchor.rootView, Gravity.TOP or Gravity.END, margin, top)
        window = popup

        loading = scope.launch {
            val loaded = host.load()
            if (loaded == null) {
                message(R.string.player_notifications_unavailable)
            } else {
                items = loaded
                render(PanelFocus.Card(0))
                markRead()
            }
        }
    }

    fun dismiss() {
        window?.dismiss()
        window = null
    }

    private fun message(text: Int) {
        val view = content ?: return
        val list = view.findViewById<LinearLayout>(R.id.notification_list)
        list.removeAllViews()
        val line = inflate(R.layout.player_notification_message, list) as TextView
        line.setText(text)
        list.addView(line)
    }

    private fun inflate(layout: Int, parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(layout, parent, false)

    private fun render(focus: PanelFocus) {
        val view = content ?: return
        val shown = notificationView(items, filter)
        filter = shown.filter
        val tabs = view.findViewById<LinearLayout>(R.id.notification_tabs)
        showTabs(tabs, shown)
        val list = view.findViewById<LinearLayout>(R.id.notification_list)
        list.removeAllViews()
        val cards = showCards(list, shown.cards)
        if (cards.isEmpty()) {
            message(R.string.player_notifications_empty)
        } else {
            list.addView(footer(list))
        }
        fit()

        val target = when (focus) {
            is PanelFocus.Card -> cards.getOrNull(focus.index.coerceAtMost(cards.lastIndex))
            is PanelFocus.Tab -> tabs.children.firstOrNull { it.tag == focus.filter }
        } ?: tabs.children.firstOrNull { it.isSelected }
        target?.run { post { requestFocus() } }
    }

    /** Aussi haut que son contenu, sans dépasser l'écran : la liste défile. */
    private fun fit() {
        val view = content ?: return
        val popup = window ?: return
        view.measure(
            MeasureSpec.makeMeasureSpec(popup.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        // La place de la barre n'est prise que si la liste défile, comme sur le web : sinon les images sont décalées
        val scroll = view.findViewById<View>(R.id.notification_list).parent as ScrollView
        scroll.scrollBarStyle =
            if (view.measuredHeight > room) View.SCROLLBARS_INSIDE_INSET else View.SCROLLBARS_INSIDE_OVERLAY
        popup.update(popup.width, view.measuredHeight.coerceAtMost(room))
    }

    private fun showTabs(tabs: LinearLayout, shown: NotificationView) {
        tabs.removeAllViews()
        // « Tout » seul n'est pas un choix : pas de bande vide à sa place
        (tabs.parent as View).isVisible = shown.filters.size > 1
        if (shown.filters.size < 2) return
        shown.filters.forEach { name ->
            val tab = inflate(R.layout.player_notification_tab, tabs) as TextView
            tab.text = filterName(tabs, name)
            tab.tag = name
            tab.isSelected = name == shown.filter
            tab.typeface = Typeface.defaultFromStyle(if (tab.isSelected) Typeface.BOLD else Typeface.NORMAL)
            tab.setOnClickListener {
                filter = name
                render(PanelFocus.Tab(name))
                scope.launch { markRead() }
            }
            tabs.addView(tab)
        }
    }

    private fun filterName(view: View, name: String): String {
        val known = when (name) {
            FILTER_ALL -> R.string.player_notifications_all
            "Movie" -> R.string.player_notifications_movies
            "Series" -> R.string.player_notifications_series
            "Music" -> R.string.player_notifications_music
            "Other" -> R.string.player_notifications_other
            FILTER_FAVORITES -> R.string.player_notifications_favorites
            else -> return name
        }
        return view.context.getString(known)
    }

    /** La première carte en grand, les autres sous leur période. Rend les cartes, qui prennent la sélection. */
    private fun showCards(list: LinearLayout, cards: List<NotificationCard>): List<View> {
        var section: NotificationSection? = null
        val now = System.currentTimeMillis()
        return cards.mapIndexed { index, card ->
            val hero = index == 0
            if (!hero) {
                val current = sectionOf(card.latest.createdMs, now, ZoneId.systemDefault())
                if (current != section) {
                    section = current
                    val header = inflate(R.layout.player_notification_section, list)
                    header.findViewById<TextView>(R.id.notification_section_title).setText(sectionName(current))
                    list.addView(header)
                }
            }
            val layout = if (hero) R.layout.player_notification_hero else R.layout.player_notification_card
            val row = inflate(layout, list)
            bind(row, card, now, hero)
            val cross = row.findViewById<View>(R.id.notification_dismiss)
            cross.setOnClickListener { dismissCard(card, index) }
            list.addView(row)
            row.findViewById<View>(R.id.notification_card).apply {
                setOnClickListener {
                    val target = card.targetId
                    dismiss()
                    host.onOpen(target)
                }
                linkCross(this, cross)
            }
        }
    }

    /** Comme sur le web : la croix n'apparaît que sur la carte sélectionnée, on y va par la droite. */
    private fun linkCross(card: View, cross: View) {
        val rtl = card.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val towards = if (rtl) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val back = if (rtl) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        card.setOnKeyListener { _, key, event ->
            key == towards && event.action == KeyEvent.ACTION_DOWN && cross.requestFocus()
        }
        // Haut et bas repartent de la carte : de croix en croix, un OK de trop retirerait un titre
        cross.setOnKeyListener { _, key, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (key) {
                back -> card.requestFocus()
                KeyEvent.KEYCODE_DPAD_UP -> card.focusSearch(View.FOCUS_UP)?.requestFocus() == true
                KeyEvent.KEYCODE_DPAD_DOWN -> card.focusSearch(View.FOCUS_DOWN)?.requestFocus() == true
                else -> false
            }
        }
        // Hors de sa carte la croix n'est pas atteignable : depuis un onglet, la droite tombait sur elle
        cross.isFocusable = false
        val reveal = View.OnFocusChangeListener { _, _ ->
            val active = card.isFocused || cross.isFocused
            cross.isFocusable = active
            // Comme sur le web : un peu transparente tant qu'elle n'est pas choisie
            cross.alpha = when {
                cross.isFocused -> 1f
                active -> CROSS_ALPHA
                else -> 0f
            }
        }
        card.onFocusChangeListener = reveal
        cross.onFocusChangeListener = reveal
    }

    private fun sectionName(section: NotificationSection) = when (section) {
        NotificationSection.TODAY -> R.string.player_notifications_today
        NotificationSection.WEEK -> R.string.player_notifications_week
        NotificationSection.OLDER -> R.string.player_notifications_older
    }

    private fun bind(row: View, card: NotificationCard, now: Long, hero: Boolean) {
        val context = row.context
        val resources = context.resources
        val words = NotificationWords(
            season = { context.getString(R.string.player_season, it) },
            episodes = { resources.getQuantityString(R.plurals.player_notifications_episodes, it, it) },
            tracks = { resources.getQuantityString(R.plurals.player_notifications_tracks, it, it) },
            episodePrefix = context.getString(R.string.player_notifications_episode_prefix),
        )
        val title = cardTitle(card)
        row.findViewById<TextView>(R.id.notification_title).text =
            if (card.isFavorite) context.getString(R.string.player_notifications_starred, title) else title
        val locale: Locale = resources.configuration.locales[0]
        val time = shortWhen(card.latest.createdMs, now, ZoneId.systemDefault(), locale) {
            DateFormat.getTimeFormat(context).format(Date(it))
        }
        val subtitle = cardSubtitle(card, words)
        row.findViewById<TextView>(R.id.notification_subtitle).text =
            if (subtitle.isEmpty()) time else "$time • $subtitle"
        val badges = cardBadges(card, seen, filter, badgeWords(row))
        showBadges(row.findViewById(R.id.notification_badges), badges, hero)
        // Le liseré de gauche dit la même chose que le premier badge
        row.findViewById<View>(R.id.notification_stripe)?.run {
            val first = badges.firstOrNull()
            // Invisible plutôt qu'absent : les vignettes restent alignées
            isInvisible = first == null
            if (first != null) setBackgroundColor(ContextCompat.getColor(context, colorOf(first.color)))
        }
        val image = row.findViewById<ImageView>(R.id.notification_image)
        if (hero) loadHeroImage(image, card) else loadThumbnail(image, card)
    }

    private fun badgeWords(view: View): BadgeWords {
        val context = view.context
        return BadgeWords(
            new = context.getString(R.string.player_notifications_new),
            added = context.getString(R.string.player_notifications_added),
            addedTo = { context.getString(R.string.player_notifications_added_to, it) },
            upgrade = context.getString(R.string.player_notifications_upgrade),
            kinds = mapOf(
                "quality" to context.getString(R.string.player_notifications_quality),
                "codec" to context.getString(R.string.player_notifications_codec),
                "audio" to context.getString(R.string.player_notifications_audio),
            ),
        )
    }

    private fun colorOf(color: BadgeColor) = when (color) {
        BadgeColor.NEW -> R.color.player_notification_new
        BadgeColor.UPGRADE -> R.color.player_notification_upgrade
        BadgeColor.COLLECTION -> R.color.player_notification_collection
    }

    private fun showBadges(container: LinearLayout, badges: List<CardBadge>, hero: Boolean) {
        container.isVisible = badges.isNotEmpty()
        badges.forEach { badge ->
            val view = inflate(R.layout.player_notification_badge, container) as TextView
            view.text = badge.text
            if (hero) {
                view.textSize = HERO_BADGE_SP
                val side = view.paddingTop * 3
                view.setPadding(side, view.paddingTop, side, view.paddingBottom)
            }
            view.background.mutate().setTint(ContextCompat.getColor(container.context, colorOf(badge.color)))
            container.addView(view)
        }
    }

    private fun loadThumbnail(image: ImageView, card: NotificationCard) {
        val item = card.latest
        val music = item.type == "Audio"
        val width = image.resources.getDimensionPixelSize(R.dimen.player_notification_thumb_width)
        val height = image.resources.getDimensionPixelSize(R.dimen.player_notification_thumb_height)
        if (music) image.scaleType = ImageView.ScaleType.FIT_CENTER
        val primary = imagePath(card.imageId, "Primary", width, height, item.primaryTag)
        val fallback = item.seriesId?.takeIf(String::isNotEmpty)?.let { imagePath(it, "Primary", width, height) }
        load(image, primary, fallback)
    }

    private fun loadHeroImage(image: ImageView, card: NotificationCard) {
        val item = card.latest
        val resources = image.resources
        val width = resources.getDimensionPixelSize(R.dimen.player_notification_width)
        val height = resources.getDimensionPixelSize(R.dimen.player_notification_hero_height)
        val series = item.seriesId?.takeIf(String::isNotEmpty)
        val tag = item.backdropTags?.firstOrNull()
        val fallback = imagePath(series ?: card.imageId, "Primary", width, height)
        val backdrop = when {
            card.isGroup -> imagePath(card.imageId, "Backdrop/0", width, height)
            tag != null -> imagePath(card.imageId, "Backdrop/0", width, height, tag)
            else -> fallback
        }
        load(image, backdrop, fallback.takeIf { it != backdrop })
    }

    private fun load(image: ImageView, path: String, fallback: String?) {
        val request = ImageRequest.Builder(image.context)
            .data(host.serverUrl().trimEnd('/') + path)
            .target(image)
            .listener(onError = { _, _ -> if (fallback != null) image.post { load(image, fallback, null) } })
            .build()
        imageLoader.enqueue(request)
    }

    private fun footer(list: LinearLayout): View {
        val footer = inflate(R.layout.player_notification_footer, list) as TextView
        footer.text = when (filter) {
            FILTER_ALL -> list.context.getString(R.string.player_notifications_clear_all)
            FILTER_FAVORITES -> list.context.getString(R.string.player_notifications_clear_favorites)
            else -> list.context.getString(R.string.player_notifications_clear_category, filterName(list, filter))
        }
        // Comme sur le web, sans confirmation
        footer.setOnClickListener { clear() }
        footer.updateLayoutParams<LinearLayout.LayoutParams> { width = LinearLayout.LayoutParams.MATCH_PARENT }
        return footer
    }

    private fun dismissCard(card: NotificationCard, index: Int) {
        if (removal?.isActive == true) return
        val ids = dismissedIds(items, card, filter)
        remove(NotificationAction.Dismiss(ids), ids.toSet(), PanelFocus.Card(index))
    }

    private fun clear() {
        if (removal?.isActive == true) return
        if (filter == FILTER_ALL) {
            remove(NotificationAction.ClearAll, items.map { it.id }.toSet(), PanelFocus.Card(0))
        } else {
            val ids = categoryIds(items, filter)
            remove(NotificationAction.ClearCategory(ids, filter), ids.toSet(), PanelFocus.Card(0))
        }
    }

    /** Retiré de l'écran tout de suite, remis si le serveur refuse. */
    private fun remove(action: NotificationAction, ids: Set<String>, focus: PanelFocus) {
        val before = items
        items = items.filterNot { it.id in ids }
        render(focus)
        removal = scope.launch {
            if (!host.send(action)) {
                items = before
                render(focus)
            }
            host.onCount(unseenCount(items))
        }
    }

    /** Comme le web : ce qui est à l'écran est lu, le compte de la cloche suit. */
    private suspend fun markRead() {
        val ids = unreadOnScreen(items, filter).toSet()
        if (ids.isEmpty()) return
        seen += ids
        items = items.map { if (it.id in ids) it.copy(isRead = true) else it }
        host.onCount(unseenCount(items))
        host.send(NotificationAction.MarkRead(ids.toList()))
    }
}
