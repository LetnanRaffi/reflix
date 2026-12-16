package com.lagradost.cloudstream3.ui.home

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.lagradost.cloudstream3.CommonActivity.showToast
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.databinding.DialogQuickInfoBinding
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.ui.BaseBottomSheetDialogFragment
import com.lagradost.cloudstream3.ui.BaseFragment
import com.lagradost.cloudstream3.ui.result.START_ACTION_RESUME_LATEST
import com.lagradost.cloudstream3.ui.settings.Globals.TV
import com.lagradost.cloudstream3.ui.settings.Globals.isLayout
import com.lagradost.cloudstream3.utils.AppContextUtils.html
import com.lagradost.cloudstream3.utils.AppContextUtils.loadSearchResult
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage
import com.lagradost.cloudstream3.utils.UIHelper.fixSystemBarsPadding

/**
 * Netflix-style "Quick Info Preview" bottom sheet, shown when a poster is tapped
 * on the Home screen instead of jumping straight into the full CloudX detail page.
 *
 * The sheet only knows about [SearchResponse] data, which is what the Home
 * carousel provides. Extra fields (plot, tags, duration) are hidden when not
 * available — they will appear once the user opens the full detail page.
 */
class QuickInfoBottomSheet(
    private val item: SearchResponse
) : BaseBottomSheetDialogFragment<DialogQuickInfoBinding>(
    BaseFragment.BindingCreator.Inflate(DialogQuickInfoBinding::inflate)
) {
    companion object {
        const val TAG = "QuickInfoBottomSheet"

        fun newInstance(item: SearchResponse): QuickInfoBottomSheet =
            QuickInfoBottomSheet(item)
    }

    override fun fixLayout(view: View) {
        fixSystemBarsPadding(
            view,
            padBottom = true,
            padLeft = isLayout(TV)
        )
    }

    override fun getTheme(): Int = R.style.AlertDialogCustom

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? BottomSheetDialog ?: return
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.isDraggable = true
        dialog.behavior.isHideable = true

        // Netflix-style smooth slide-up when the sheet appears.
        dialog.findViewById<View>(
            com.google.android.material.R.id.design_bottom_sheet
        )?.apply {
            alpha = 0f
            translationY = 60f
            animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(280)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    override fun onBindingCreated(binding: DialogQuickInfoBinding) {
        binding.quickInfoTitle.text = item.name.html()

        binding.quickInfoBackdrop.loadImage(item.posterUrl) {
            error { null }
        }

        // year is present on MovieSearchResponse / AnimeSearchResponse / TvSeriesSearchResponse,
        // but not on the bare SearchResponse interface, so reflectively read it.
        val year = item.yearReflection
        val scoreText = item.score?.toStringNull(0.1, 10, 1, false)
        val metaParts = buildList {
            year?.let { add(it.toString()) }
            scoreText?.let { add(it) }
            when (item.type) {
                TvType.Movie -> add(getString(R.string.filter_movies))
                TvType.TvSeries, TvType.Anime -> add(getString(R.string.filter_shows))
                TvType.Anime -> add(getString(R.string.filter_anime))
                else -> {}
            }
        }
        binding.quickInfoMeta.text = metaParts.joinToString("  •  ")
        binding.quickInfoMeta.isVisible = metaParts.isNotEmpty()

        binding.quickInfoTags.isVisible = false
        binding.quickInfoSynopsis.text = getString(R.string.quick_info_no_synopsis)

        // Fetch real plot/year/duration from the provider in background.
        loadDetailsAsync(binding)

        // TOP 10 badge for strongly rated titles.
        binding.quickInfoTop10.isVisible = (item.score?.toFloat(10) ?: 0f) >= 8f

        binding.quickInfoClose.setOnClickListener { dismiss() }

        binding.quickInfoPlay.setOnClickListener {
            dismiss()
            activity?.loadSearchResult(item, START_ACTION_RESUME_LATEST)
        }

        binding.quickInfoMyList.setOnClickListener {
            // SearchResponse from the home carousel doesn't carry a persisted bookmark id;
            // mirror the visual state until the detail page is opened.
            isInMyList = !isInMyList
            binding.quickInfoMyList.alpha = if (isInMyList) 0.6f else 1f
        }

        binding.quickInfoDownload.setOnClickListener {
            dismiss()
            showToast(R.string.quick_info_open_downloads, Toast.LENGTH_SHORT)
            activity?.loadSearchResult(item)
        }

        binding.quickInfoShare.setOnClickListener {
            dismiss()
            shareItem()
        }
    }

    private var isInMyList: Boolean = false

    private fun loadDetailsAsync(binding: DialogQuickInfoBinding) {
        com.lagradost.cloudstream3.utils.Coroutines.ioSafe {
            try {
                val api = com.lagradost.cloudstream3.APIHolder.getApiFromNameNull(item.apiName)
                    ?: com.lagradost.cloudstream3.APIHolder.getApiFromUrlNull(item.url)
                if (api == null) return@ioSafe

                val response = api.load(item.url, com.lagradost.cloudstream3.TvType.Movie)
                    ?: return@ioSafe

                val plot = response.plot
                val tags = response.tags
                val year = response.year
                val duration = response.duration

                com.lagradost.cloudstream3.utils.Coroutines.main {
                    if (!isAdded) return@main
                    binding.quickInfoSynopsis.text = plot?.html()
                        ?: getString(R.string.quick_info_no_synopsis)

                    if (!tags.isNullOrEmpty()) {
                        binding.quickInfoTags.text = tags.joinToString(" • ")
                        binding.quickInfoTags.isVisible = true
                    }

                    val metaParts = buildList {
                        year?.let { add(it.toString()) }
                        item.score?.toStringNull(0.1, 10, 1, false)?.let { add(it) }
                        duration?.let { add(getString(R.string.quick_info_minutes, it)) }
                    }
                    if (metaParts.isNotEmpty()) {
                        binding.quickInfoMeta.text = metaParts.joinToString("  •  ")
                        binding.quickInfoMeta.isVisible = true
                    }
                }
            } catch (t: Throwable) {
                com.lagradost.cloudstream3.mvvm.logError(t)
            }
        }
    }

    private fun shareItem() {
        val context = context ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, item.name)
        }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.result_share)))
        } catch (t: Throwable) {
            logError(t)
        }
    }
}

/** SearchResponse itself has no year, but its concrete data classes do. */
private val SearchResponse.yearReflection: Int?
    get() = when (this) {
        is com.lagradost.cloudstream3.MovieSearchResponse -> year
        is com.lagradost.cloudstream3.AnimeSearchResponse -> year
        is com.lagradost.cloudstream3.TvSeriesSearchResponse -> year
        else -> null
    }
