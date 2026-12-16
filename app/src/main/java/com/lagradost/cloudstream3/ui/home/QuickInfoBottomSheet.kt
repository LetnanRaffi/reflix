package com.lagradost.cloudstream3.ui.home

import android.content.Intent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.lagradost.cloudstream3.APIHolder.getApiFromNameNull
import com.lagradost.cloudstream3.APIHolder.getApiFromUrlNull
import com.lagradost.cloudstream3.APIHolder.unixTimeMS
import com.lagradost.cloudstream3.CommonActivity.showToast
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.databinding.DialogQuickInfoBinding
import com.lagradost.cloudstream3.fixUrl
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.ui.APIRepository
import com.lagradost.cloudstream3.ui.BaseBottomSheetDialogFragment
import com.lagradost.cloudstream3.ui.BaseFragment
import com.lagradost.cloudstream3.ui.WatchType
import com.lagradost.cloudstream3.ui.result.START_ACTION_RESUME_LATEST
import com.lagradost.cloudstream3.ui.result.getId
import com.lagradost.cloudstream3.ui.settings.Globals.TV
import com.lagradost.cloudstream3.ui.settings.Globals.isLayout
import com.lagradost.cloudstream3.utils.AppContextUtils.html
import com.lagradost.cloudstream3.utils.AppContextUtils.loadSearchResult
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage
import com.lagradost.cloudstream3.utils.UIHelper.fixSystemBarsPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Netflix-style "Quick Info Preview" bottom sheet, shown on a poster long-press;
 * a normal tap goes straight to the full detail page.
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

    private var loadedResponse: LoadResponse? = null
    private var isInMyList: Boolean = false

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

    private fun resolveBookmarkId(): Int {
        loadedResponse?.let { return it.getId() }
        val existing = DataStoreHelper.getAllBookmarkedData().firstOrNull {
            it.url == item.url && it.apiName == item.apiName
        }
        if (existing?.id != null) return existing.id!!
        val baseUrl = getApiFromNameNull(item.apiName)?.mainUrl ?: ""
        return item.id ?: item.url.replace(baseUrl, "").replace("/", "").hashCode()
    }

    private fun checkIsInMyList(): Boolean {
        val existing = DataStoreHelper.getAllBookmarkedData().any {
            it.url == item.url && it.apiName == item.apiName
        }
        if (existing) return true
        val id = resolveBookmarkId()
        return DataStoreHelper.getResultWatchState(id) != WatchType.NONE
    }

    private fun updateMyListUi(binding: DialogQuickInfoBinding) {
        val label = getString(R.string.my_list)
        if (isInMyList) {
            binding.quickInfoMyListIcon.setImageResource(R.drawable.ic_baseline_check_24)
            binding.quickInfoMyListText.text = "✓ $label"
            binding.quickInfoMyList.alpha = 1f
        } else {
            binding.quickInfoMyListIcon.setImageResource(R.drawable.ic_baseline_add_24)
            binding.quickInfoMyListText.text = label
            binding.quickInfoMyList.alpha = 1f
        }
    }

    private fun toggleMyList(binding: DialogQuickInfoBinding) {
        val existing = DataStoreHelper.getAllBookmarkedData().firstOrNull {
            it.url == item.url && it.apiName == item.apiName
        }
        val targetId = existing?.id ?: resolveBookmarkId()

        if (isInMyList) {
            DataStoreHelper.deleteBookmarkedData(targetId)
            isInMyList = false
            showToast("Dihapus dari My List", Toast.LENGTH_SHORT)
        } else {
            val loaded = loadedResponse
            val now = unixTimeMS
            DataStoreHelper.setResultWatchState(targetId, WatchType.PLANTOWATCH.internalId)
            DataStoreHelper.setBookmarkedData(
                targetId,
                DataStoreHelper.BookmarkedData(
                    bookmarkedTime = existing?.bookmarkedTime ?: now,
                    id = targetId,
                    latestUpdatedTime = now,
                    name = loaded?.name ?: item.name,
                    url = loaded?.url ?: item.url,
                    apiName = loaded?.apiName ?: item.apiName,
                    type = loaded?.type ?: item.type,
                    posterUrl = loaded?.posterUrl ?: item.posterUrl,
                    year = loaded?.year ?: item.yearReflection,
                    syncData = loaded?.syncData,
                    quality = item.quality,
                    posterHeaders = loaded?.posterHeaders ?: item.posterHeaders,
                    plot = loaded?.plot,
                    score = loaded?.score ?: item.score,
                    tags = loaded?.tags,
                )
            )
            isInMyList = true
            showToast("Ditambahkan ke My List", Toast.LENGTH_SHORT)
        }

        updateMyListUi(binding)
        MainActivity.bookmarksUpdatedEvent(true)
        MainActivity.reloadLibraryEvent(true)
    }

    override fun onBindingCreated(binding: DialogQuickInfoBinding) {
        binding.quickInfoTitle.text = item.name.html()

        binding.quickInfoBackdrop.loadImage(item.posterUrl) {
            error { null }
        }

        val year = item.yearReflection
        val scoreText = item.score?.toStringNull(0.1, 10, 1, false)
        val metaParts = buildList {
            year?.let { add(it.toString()) }
            scoreText?.let { add(it) }
            when (item.type) {
                TvType.Movie, TvType.AnimeMovie -> add(getString(R.string.filter_movies))
                TvType.TvSeries -> add(getString(R.string.filter_shows))
                TvType.Anime, TvType.OVA -> add(getString(R.string.filter_anime))
                else -> {}
            }
        }
        binding.quickInfoMeta.text = metaParts.joinToString("  •  ")
        binding.quickInfoMeta.isVisible = metaParts.isNotEmpty()

        binding.quickInfoTags.isVisible = false
        binding.quickInfoSynopsis.text = getString(R.string.quick_info_no_synopsis)

        isInMyList = checkIsInMyList()
        updateMyListUi(binding)

        // Fetch real plot/year/duration from the provider in Dispatchers.IO
        loadDetailsAsync(binding)

        // TOP 10 badge for strongly rated titles.
        binding.quickInfoTop10.isVisible = (item.score?.toFloat(10) ?: 0f) >= 8f

        binding.quickInfoClose.setOnClickListener { dismiss() }

        binding.quickInfoPlay.setOnClickListener {
            dismiss()
            activity?.loadSearchResult(item, START_ACTION_RESUME_LATEST)
        }

        binding.quickInfoMore.setOnClickListener {
            dismiss()
            activity?.loadSearchResult(item)
        }

        binding.quickInfoMyList.setOnClickListener {
            toggleMyList(binding)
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

    private fun loadDetailsAsync(binding: DialogQuickInfoBinding) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    val api = getApiFromNameNull(item.apiName)
                        ?: getApiFromUrlNull(item.url)
                        ?: return@withContext null

                    withTimeoutOrNull(8_000L) {
                        val repoRes = APIRepository(api).load(item.url)
                        if (repoRes is Resource.Success) {
                            repoRes.value
                        } else {
                            api.load(api.fixUrl(item.url))
                        }
                    }
                } ?: return@launch

                if (!isAdded) return@launch
                loadedResponse = response

                val cleanPlot = response.plot?.trim()
                if (!cleanPlot.isNullOrEmpty()) {
                    binding.quickInfoSynopsis.text = cleanPlot.html()
                }

                val tags = response.tags?.filter { it.isNotBlank() }
                if (!tags.isNullOrEmpty()) {
                    binding.quickInfoTags.text = tags.joinToString(" • ")
                    binding.quickInfoTags.isVisible = true
                }

                val metaParts = buildList {
                    (response.year ?: item.yearReflection)?.let { add(it.toString()) }
                    (response.score ?: item.score)?.toStringNull(0.1, 10, 1, false)?.let { add(it) }
                    response.duration?.takeIf { it > 0 }?.let {
                        add(getString(R.string.quick_info_minutes, it))
                    }
                }
                if (metaParts.isNotEmpty()) {
                    binding.quickInfoMeta.text = metaParts.joinToString("  •  ")
                    binding.quickInfoMeta.isVisible = true
                }

                isInMyList = checkIsInMyList()
                updateMyListUi(binding)
            } catch (t: Throwable) {
                logError(t)
            }
        }
    }

    private fun shareItem() {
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
