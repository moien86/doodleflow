package com.doodleflow.core.domain.access

/** Where the DoodleFlow server is and what to tell it about this build. A blank [url] means there is none. */
data class ServerConfig(val url: String = "", val appVersion: String = "")
