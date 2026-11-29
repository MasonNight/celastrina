package dev.celastrina.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.celastrina.core.source.Stream

/** Browsing the live Lookup does not touch the session. Only a committed choice replaces playback. */
internal fun chooseStreamAction(request: PlayRequest, choose: (Stream) -> Unit) =
    PlayerAction("choose-stream", "Choose Stream") { close ->
        val lookup by request.lookup.lookups.collectAsState()
        ChooseStreamScreen(request.title, lookup) { stream ->
            choose(stream)
            close()
        }
    }
