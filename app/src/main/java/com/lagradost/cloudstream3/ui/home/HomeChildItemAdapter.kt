package com.lagradost.cloudstream3.ui.home

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.preference.PreferenceManager
import androidx.viewbinding.ViewBinding
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.databinding.HomeRemoveGridBinding
import com.lagradost.cloudstream3.databinding.HomeRemoveGridExpandedBinding
import com.lagradost.cloudstream3.databinding.HomeResultGridBinding
import com.lagradost.cloudstream3.databinding.HomeResultGridExpandedBinding
import com.lagradost.cloudstream3.databinding.HomeResultTop10Binding
import com.lagradost.cloudstream3.ui.BaseAdapter
import com.lagradost.cloudstream3.ui.BaseDiffCallback
import com.lagradost.cloudstream3.ui.ViewHolderState
import com.lagradost.cloudstream3.ui.newSharedPool
import com.lagradost.cloudstream3.ui.search.SEARCH_ACTION_LOAD
import com.lagradost.cloudstream3.ui.search.SEARCH_ACTION_SHOW_METADATA
import com.lagradost.cloudstream3.ui.search.SearchClickCallback
import com.lagradost.cloudstream3.ui.search.SearchResultBuilder
import com.lagradost.cloudstream3.ui.settings.Globals.EMULATOR
import com.lagradost.cloudstream3.ui.settings.Globals.TV
import com.lagradost.cloudstream3.ui.settings.Globals.isLayout
import com.lagradost.cloudstream3.utils.UIHelper.isBottomLayout
import com.lagradost.cloudstream3.utils.UIHelper.toPx

class HomeScrollViewHolderState(view: ViewBinding) : ViewHolderState<Boolean>(view) {
    // very shitty that we cant store the state when the view clears,
    // but this is because the focus clears before the view is removed
    // so we have to manually store it
    var wasFocused: Boolean = false
    override fun save(): Boolean = wasFocused
    override fun restore(state: Boolean) {
        if (state) {
            wasFocused = false
            // only refocus if tv
            if (isLayout(TV)) {
                itemView.requestFocus()
            }
        }
    }
}

/** Remember to set `updatePosterSize` to cache the poster size,
 * otherwise the width and height is unset */
open class HomeChildItemAdapter(
    id: Int,
    var nextFocusUp: Int? = null,
    var nextFocusDown: Int? = null,
    var clickCallback: (SearchClickCallback) -> Unit,
) :
    BaseAdapter<SearchResponse, Boolean>(
        id, diffCallback = BaseDiffCallback(
            itemSame = { a, b ->
                a.url == b.url && a.name == b.name
            },
            contentSame = { a, b ->
                a == b
            })
    ) {
    var hasNext: Boolean = false
    var isTop10: Boolean = false
    var isHorizontal: Boolean = false
        set(value) {
            field = value
            updateCachedPosterSize()
        }

    private fun updateCachedPosterSize() {
        setWidth = if (!isHorizontal) {
            minPosterSize
        } else {
            maxPosterSize
        }
        setHeight = if (!isHorizontal) {
            maxPosterSize
        } else {
            minPosterSize
        }
    }

    init {
        updateCachedPosterSize()
    }

    protected var setWidth = 0
    protected var setHeight = 0

    override fun customContentViewType(item: SearchResponse): Int = if (isTop10) 1 else 0

    override fun onCreateCustomContent(
        parent: ViewGroup,
        viewType: Int
    ): ViewHolderState<Boolean> {
        val inflater = LayoutInflater.from(parent.context)
        if (viewType == 1) {
            val binding = HomeResultTop10Binding.inflate(inflater, parent, false)
            return HomeScrollViewHolderState(binding)
        }
        val expanded = parent.context.isBottomLayout()
        val binding = if (expanded) HomeResultGridExpandedBinding.inflate(
            inflater,
            parent,
            false
        ) else HomeResultGridBinding.inflate(inflater, parent, false)
        return HomeScrollViewHolderState(binding)
    }

    override fun onCreateContent(parent: ViewGroup): ViewHolderState<Boolean> {
        return onCreateCustomContent(parent, 0)
    }

    companion object {
        // The vast majority of the lag comes from creating the view
        // This simply shares the views between all HomeChildItemAdapter
        val sharedPool =
            newSharedPool {
                setMaxRecycledViews(CONTENT, 20)
                setMaxRecycledViews(CONTENT or 1, 15)
            }

        var minPosterSize: Int = 0
        var maxPosterSize: Int = 0

        fun updatePosterSize(context: Context, value: Int? = null) {
            val scale = value ?: PreferenceManager.getDefaultSharedPreferences(context)
                ?.getInt(context.getString(R.string.poster_size_key), 0) ?: 0
            // Scale by +10% per step
            val mul = 1.0f + scale * 0.1f
            minPosterSize = (120.toPx.toFloat() * mul).toInt()
            maxPosterSize = (180.toPx.toFloat() * mul).toInt()
        }

        fun updateLayoutParms(layout: FrameLayout, width: Int, height: Int) {
            val params = layout.layoutParams
            if (params.height == height && params.width == width) return

            params.width = width
            params.height = height

            layout.layoutParams = params
        }
    }

    protected fun applyBinding(holder: ViewHolderState<Boolean>, isFirstItem: Boolean) {
        when (val binding = holder.view) {
            is HomeResultGridBinding -> {
                updateLayoutParms(binding.backgroundCard, setWidth, setHeight)
            }

            is HomeResultGridExpandedBinding -> {
                updateLayoutParms(binding.backgroundCard, setWidth, setHeight)

                if (isFirstItem) { // to fix tv
                    binding.backgroundCard.nextFocusLeftId = R.id.nav_rail_view
                }
            }

            is HomeResultTop10Binding -> {
                updateLayoutParms(binding.backgroundCard, setWidth, setHeight)
            }
        }
    }

    override fun onBindContent(
        holder: ViewHolderState<Boolean>,
        item: SearchResponse,
        position: Int
    ) {
        applyBinding(holder, position == 0)

        SearchResultBuilder.bind(
            clickCallback = { click ->
                // ok, so here we hijack the callback to fix the focus
                when (click.action) {
                    SEARCH_ACTION_LOAD -> {
                        (holder as? HomeScrollViewHolderState)?.wasFocused = true
                    }
                    SEARCH_ACTION_SHOW_METADATA -> {
                        // Long-press is the deliberate preview gesture. A normal
                        // tap must always open ResultFragment immediately.
                        if (!isLayout(TV or EMULATOR)) {
                            showQuickInfoPreview(click)
                            return@bind
                        }
                    }
                }
                clickCallback(click)
            },
            item,
            position,
            holder.itemView,
            nextFocusUp,
            nextFocusDown
        )

        (holder.view as? HomeResultGridBinding)?.apply {
            imageText.isGone = true
            titleShadow.isGone = true
            episodeText.isGone = true
        }

        (holder.view as? HomeResultTop10Binding)?.apply {
            imageText.isGone = true
            titleShadow.isGone = true
            episodeText.isGone = true
            val isSkeleton = item is HomeViewModel.LoadingSearchResponse
            top10RankNumber.isVisible = !isSkeleton
            if (!isSkeleton) {
                top10RankNumber.text = (position + 1).coerceIn(1, 10).toString()
            }
        }

        holder.itemView.tag = position
    }

    /** Shows the Netflix-style Quick Info bottom sheet for the tapped poster. */
    private fun showQuickInfoPreview(callback: SearchClickCallback) {
        val view = callback.view
        val context = view.context
        val activity = context?.let { ctx ->
            var c: android.content.Context? = ctx
            while (c is android.content.ContextWrapper) {
                if (c is androidx.fragment.app.FragmentActivity) return@let c
                c = c.baseContext
            }
            null
        } ?: return

        QuickInfoBottomSheet.newInstance(callback.card)
            .show(activity.supportFragmentManager, QuickInfoBottomSheet.TAG)
    }
}
