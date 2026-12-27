package org.jellyfin.mobile.utils

import android.app.PendingIntent
import android.media.session.PlaybackState
import android.util.Rational
import org.jellyfin.mobile.BuildConfig

@Suppress("MagicNumber")
object Constants {
    // App Info
    // TV build: name shown in the server dashboard. Plain ASCII only, it travels in HTTP headers
    const val APP_INFO_NAME = "Meduse TV"
    const val APP_INFO_VERSION: String = BuildConfig.VERSION_NAME

    // Webapp constants
    const val MINIMUM_WEB_VIEW_VERSION = 80
    const val SHOW_PROGRESS_BAR_DELAY = 1000L
    const val INITIAL_CONNECTION_TIMEOUT = 10000L // 10 seconds
    val MAIN_BUNDLE_PATH_REGEX = Regex(""".*/main\.[^/\s]+\.bundle\.js""")
    const val CAST_SDK_PATH = "cast_sender.js"
    const val SESSION_CAPABILITIES_PATH = "sessions/capabilities/full"

    const val FRAGMENT_CONNECT_EXTRA_ERROR = "org.jellyfin.mobile.intent.extra.ERROR"
    const val FRAGMENT_WEB_VIEW_EXTRA_SERVER = "org.jellyfin.mobile.intent.extra.SERVER"

    // Preference keys
    const val PREF_SERVER_ID = "pref_server_id"
    const val PREF_USER_ID = "pref_user_id"
    const val PREF_IGNORE_WEBVIEW_CHECKS = "pref_ignore_webview_checks"
    const val PREF_VIDEO_PLAYER_TYPE = "pref_video_player_type"
    const val PREF_EXOPLAYER_DIRECT_PLAY_ASS = "pref_exoplayer_direct_play_ass"
    const val PREF_TV_WEBVIEW_DEBUGGING = "pref_tv_webview_debugging"
    const val PREF_PLAYER_BITRATE = "pref_player_bitrate"
    const val PREF_EXOPLAYER_NETWORK_BUFFER = "pref_exoplayer_network_buffer"
    const val NETWORK_BUFFER_AUTO = "auto"
    const val NETWORK_BUFFER_LARGE = "large"
    const val NETWORK_BUFFER_EXTRA_LARGE = "extra_large"
    const val PREF_EXTERNAL_PLAYER_APP = "pref_external_player_app"
    const val PREF_SUBTITLE_STYLE = "pref_subtitle_style"
    const val PREF_MEDIA_SEGMENT_ACTIONS = "pref_media_segment_actions"
    const val PREF_REFUSED_VIDEO_LEVELS = "pref_tv_refused_video_levels"

    // InputManager commands
    const val PLAYBACK_MANAGER_COMMAND_PLAY = "unpause"
    const val PLAYBACK_MANAGER_COMMAND_PAUSE = "pause"
    const val PLAYBACK_MANAGER_COMMAND_PLAY_PAUSE = "playPause"
    const val PLAYBACK_MANAGER_COMMAND_PREVIOUS = "previousTrack"
    const val PLAYBACK_MANAGER_COMMAND_NEXT = "nextTrack"
    const val PLAYBACK_MANAGER_COMMAND_REWIND = "rewind"
    const val PLAYBACK_MANAGER_COMMAND_FAST_FORWARD = "fastForward"
    const val PLAYBACK_MANAGER_COMMAND_STOP = "stop"
    const val PLAYBACK_MANAGER_COMMAND_VOL_UP = "volumeUp"
    const val PLAYBACK_MANAGER_COMMAND_VOL_DOWN = "volumeDown"

    // Notification
    const val PENDING_INTENT_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    const val MEDIA_NOTIFICATION_CHANNEL_ID = "org.jellyfin.mobile.media.NOW_PLAYING"

    // Music player constants
    const val SUPPORTED_MUSIC_PLAYER_PLAYBACK_ACTIONS: Long = PlaybackState.ACTION_PLAY_PAUSE or
        PlaybackState.ACTION_PLAY or
        PlaybackState.ACTION_PAUSE or
        PlaybackState.ACTION_STOP or
        PlaybackState.ACTION_SKIP_TO_NEXT or
        PlaybackState.ACTION_SKIP_TO_PREVIOUS or
        PlaybackState.ACTION_SET_RATING
    const val MEDIA_PLAYER_NOTIFICATION_ID = 42
    const val REMOTE_PLAYER_CONTENT_INTENT_REQUEST_CODE = 100

    // Music player intent actions
    const val ACTION_SHOW_PLAYER = "org.jellyfin.mobile.intent.action.SHOW_PLAYER"
    const val ACTION_PLAY = "org.jellyfin.mobile.intent.action.PLAY"
    const val ACTION_PAUSE = "org.jellyfin.mobile.intent.action.PAUSE"
    const val ACTION_REWIND = "org.jellyfin.mobile.intent.action.REWIND"
    const val ACTION_FAST_FORWARD = "org.jellyfin.mobile.intent.action.FAST_FORWARD"
    const val ACTION_PREVIOUS = "org.jellyfin.mobile.intent.action.PREVIOUS"
    const val ACTION_NEXT = "org.jellyfin.mobile.intent.action.NEXT"
    const val ACTION_STOP = "org.jellyfin.mobile.intent.action.STOP"
    const val ACTION_REPORT = "org.jellyfin.mobile.intent.action.REPORT"

    // Music player intent extras
    const val EXTRA_PLAYER_ACTION = "action"
    const val EXTRA_ITEM_ID = "itemId"
    const val EXTRA_TITLE = "title"
    const val EXTRA_ARTIST = "artist"
    const val EXTRA_ALBUM = "album"
    const val EXTRA_IMAGE_URL = "imageUrl"
    const val EXTRA_POSITION = "position"
    const val EXTRA_DURATION = "duration"
    const val EXTRA_CAN_SEEK = "canSeek"
    const val EXTRA_IS_LOCAL_PLAYER = "isLocalPlayer"
    const val EXTRA_IS_PAUSED = "isPaused"

    // Video player constants
    const val LANGUAGE_UNDEFINED = "und"
    const val PLAYER_TIME_UPDATE_RATE = 10000L
    const val CHAPTER_MARKING_UPDATE_DELAY = 1000L
    const val SKIP_MEDIA_SEGMENT_UPDATE_DELAY = 1000L
    const val DEFAULT_CONTROLS_TIMEOUT_MS = 5000
    const val DISPLAY_PREFERENCES_ID_USER_SETTINGS = "usersettings"
    const val DISPLAY_PREFERENCES_CLIENT_EMBY = "emby"
    const val DISPLAY_PREFERENCES_SKIP_BACK_LENGTH = "skipBackLength"
    const val DISPLAY_PREFERENCES_SKIP_FORWARD_LENGTH = "skipForwardLength"
    const val DEFAULT_SKIP_BACK_MS = 10_000L
    const val DEFAULT_SKIP_FORWARD_MS = 30_000L
    const val MAX_SKIP_TO_PREV_MS = 3000L
    val ASPECT_RATIO_16_9 = Rational(16, 9)
    const val SUPPORTED_VIDEO_PLAYER_PLAYBACK_ACTIONS: Long = PlaybackState.ACTION_PLAY_PAUSE or
        PlaybackState.ACTION_PLAY or
        PlaybackState.ACTION_PAUSE or
        PlaybackState.ACTION_SEEK_TO or
        PlaybackState.ACTION_REWIND or
        PlaybackState.ACTION_FAST_FORWARD or
        PlaybackState.ACTION_STOP
    const val VIDEO_PLAYER_NOTIFICATION_ID = 99
    const val MAX_SKIP_TO_PREV_CHAPTER_MS = 10_000L
    const val TICKS_PER_MILLISECOND = 10_000L

    // Video player intent extras
    const val EXTRA_MEDIA_PLAY_OPTIONS = "org.jellyfin.mobile.MEDIA_PLAY_OPTIONS"
    const val EXTRA_WEB_PREFERENCES = "org.jellyfin.mobile.WEB_PREFERENCES"

    // External player result actions
    const val MPV_PLAYER_RESULT_ACTION = "is.xyz.mpv.MPVActivity.result"
    const val MX_PLAYER_RESULT_ACTION = "com.mxtech.intent.result.VIEW"
    const val VLC_PLAYER_RESULT_ACTION = "org.videolan.vlc.player.result"
    const val MPVKT_PLAYER_RESULT_ACTION = "live.mehiz.mpvkt.ui.player.PlayerActivity.result"

    // External player webapp events
    const val EVENT_ENDED = "Ended"
    const val EVENT_TIME_UPDATE = "TimeUpdate"
    const val EVENT_CANCELED = "Canceled"

    // Misc
    const val PERCENT_MAX = 100
}
