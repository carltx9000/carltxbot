package com.tvcast.app

enum class DeviceKind { DLNA, ROKU, DIAL }

data class TvDevice(
    val id: String,              // IP
    val name: String,
    val ip: String,
    val avTransportUrl: String? = null,   // DLNA control URL
    val renderingControlUrl: String? = null,
    val dialAppUrl: String? = null,       // DIAL Application-URL
    val isRoku: Boolean = false,
    val tvApp: Boolean = false,
) {
    val supportsDlna get() = avTransportUrl != null
    val supportsDial get() = dialAppUrl != null
    val label: String
        get() = buildList {
            if (supportsDlna) add("DLNA")
            if (tvApp) add("App TV Cast")
            if (supportsDial) add("YouTube")
            if (isRoku) add("Roku")
        }.joinToString(" • ")
}

data class SavedLink(val title: String, val url: String)

enum class MediaKind { VIDEO, AUDIO, IMAGE }

data class LocalMedia(val uri: String, val name: String, val kind: MediaKind, val mime: String)
