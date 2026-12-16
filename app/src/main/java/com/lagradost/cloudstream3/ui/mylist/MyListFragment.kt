package com.lagradost.cloudstream3.ui.mylist

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.databinding.FragmentMyListBinding
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.ui.BaseAdapter
import com.lagradost.cloudstream3.ui.BaseFragment
import com.lagradost.cloudstream3.ui.ViewHolderState
import com.lagradost.cloudstream3.ui.search.SearchClickCallback
import com.lagradost.cloudstream3.ui.search.SEARCH_ACTION_LOAD
import com.lagradost.cloudstream3.ui.search.SearchResultBuilder
import com.lagradost.cloudstream3.utils.AppContextUtils.loadSearchResult
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.UIHelper.fixSystemBarsPadding
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage

/**
 * "My List" tab — shows all bookmarked items in a Netflix-style grid.
 */
class MyListFragment : BaseFragment<FragmentMyListBinding>(
    BaseFragment.BindingCreator.Inflate(FragmentMyListBinding::inflate)
) {
    companion object {
        fun newInstance() = MyListFragment()
    }

    private val adapter = MyListAdapter(
        clickCallback = { callback ->
            activity?.loadSearchResult(callback.card)
        }
    )

    override fun fixLayout(view: View) {
        fixSystemBarsPadding(view, padTop = true, padBottom = true)
    }

    private val bookmarksListener: (Boolean) -> Unit = {
        activity?.runOnUiThread {
            if (isAdded) loadBookmarks()
        }
    }

    override fun onBindingCreated(binding: FragmentMyListBinding, savedInstanceState: Bundle?) {
        binding.myListRecycler.layoutManager = GridLayoutManager(
            requireContext(),
            3
        )
        binding.myListRecycler.adapter = adapter
        MainActivity.bookmarksUpdatedEvent += bookmarksListener

        loadBookmarks()
    }

    override fun onResume() {
        super.onResume()
        loadBookmarks()
    }

    override fun onDestroyView() {
        MainActivity.bookmarksUpdatedEvent -= bookmarksListener
        super.onDestroyView()
    }

    private fun loadBookmarks() {
        val bookmarks = DataStoreHelper.getAllBookmarkedData()
        if (bookmarks.isEmpty()) {
            adapter.submitList(emptyList())
            binding?.emptyState?.isVisible = true
            binding?.myListRecycler?.isVisible = false
        } else {
            val items = bookmarks.map { data ->
                object : SearchResponse {
                    override val name = data.name
                    override val url = data.url
                    override val apiName = data.apiName
                    override var type = data.type
                    override var posterUrl = data.posterUrl
                    override var posterHeaders = data.posterHeaders
                    override var id = data.id
                    override var quality = data.quality
                    override var score = data.score
                }
            }
            adapter.submitList(items)
            binding?.emptyState?.isVisible = false
            binding?.myListRecycler?.isVisible = true
        }
    }
}

class MyListAdapter(
    private val clickCallback: (SearchClickCallback) -> Unit
) : BaseAdapter<SearchResponse, Any>(
    id = "MyListAdapter".hashCode(),
    diffCallback = com.lagradost.cloudstream3.ui.BaseDiffCallback(
        itemSame = { a, b -> a.url == b.url && a.apiName == b.apiName },
        contentSame = { a, b -> a == b }
    )
) {
    override fun onCreateContent(parent: android.view.ViewGroup): ViewHolderState<Any> {
        val inflater = android.view.LayoutInflater.from(parent.context)
        val binding = com.lagradost.cloudstream3.databinding.HomeResultGridBinding.inflate(
            inflater, parent, false
        )
        return ViewHolderState(binding)
    }

    override fun onBindContent(
        holder: ViewHolderState<Any>,
        item: SearchResponse,
        position: Int
    ) {
        val binding = holder.view as? com.lagradost.cloudstream3.databinding.HomeResultGridBinding
            ?: return
        binding.imageView.loadImage(item.posterUrl)
        binding.imageText.isVisible = false
        binding.titleShadow.isVisible = false
        binding.episodeText.isVisible = false
        binding.backgroundCard.setOnClickListener {
            clickCallback(
                SearchClickCallback(
                    SEARCH_ACTION_LOAD,
                    it,
                    position,
                    item
                )
            )
        }
    }
}
