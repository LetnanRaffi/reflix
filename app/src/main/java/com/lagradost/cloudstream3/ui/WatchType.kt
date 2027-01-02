package com.lagradost.cloudstream3.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.lagradost.cloudstream3.R

enum class WatchType(val internalId: Int, @StringRes val stringRes: Int, @DrawableRes val iconRes: Int) {
    COMPLETED(1, R.string.type_completed, R.drawable.ic_baseline_bookmark_24),
    PLANTOWATCH(4, R.string.type_plan_to_watch, R.drawable.ic_baseline_bookmark_24),
    NONE(5, R.string.type_none, R.drawable.ic_baseline_add_24);

    val isInMyList: Boolean get() = this == PLANTOWATCH
    val isCompleted: Boolean get() = this == COMPLETED

    companion object {
        private const val LEGACY_WATCHING_ID = 0
        private const val LEGACY_ON_HOLD_ID = 2
        private const val LEGACY_DROPPED_ID = 3

        fun normalizeLegacyId(id: Int?): WatchType = when (id) {
            LEGACY_WATCHING_ID, LEGACY_ON_HOLD_ID -> PLANTOWATCH
            LEGACY_DROPPED_ID -> NONE
            else -> entries.find { value -> value.internalId == id } ?: NONE
        }

        fun fromInternalId(id: Int?) = normalizeLegacyId(id)
    }
}

enum class SyncWatchType(val internalId: Int, @StringRes val stringRes: Int, @DrawableRes val iconRes: Int) {
    NONE(-1, R.string.type_none, R.drawable.ic_baseline_add_24),
    WATCHING(0, R.string.type_watching, R.drawable.ic_baseline_bookmark_24),
    COMPLETED(1, R.string.type_completed, R.drawable.ic_baseline_bookmark_24),
    ONHOLD(2, R.string.type_on_hold, R.drawable.ic_baseline_bookmark_24),
    DROPPED(3, R.string.type_dropped, R.drawable.ic_baseline_bookmark_24),
    PLANTOWATCH(4, R.string.type_plan_to_watch, R.drawable.ic_baseline_bookmark_24),
    REWATCHING(5, R.string.type_re_watching, R.drawable.ic_baseline_bookmark_24);

    companion object {
        fun fromInternalId(id: Int?) = entries.find { value -> value.internalId == id } ?: NONE
    }
}
