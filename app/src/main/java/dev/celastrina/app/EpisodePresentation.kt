package dev.celastrina.app

import dev.celastrina.core.catalogue.Episode
import dev.celastrina.core.catalogue.TitleReference

/** The same episode: the same season and number, whatever else the Catalogue has learnt about it since. */
internal fun TitleReference.Episode.isSameAs(other: TitleReference.Episode?) = other != null && season == other.season && episode == other.episode

internal fun Episode.label(): String {
    val numbering = reference.episode!!
    val where = if (numbering.season == 0) "Special ${numbering.episode}" else "S${numbering.season} E${numbering.episode}"
    return "$where · $name"
}

