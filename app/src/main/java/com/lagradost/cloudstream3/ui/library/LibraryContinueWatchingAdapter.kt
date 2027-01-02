package com.lagradost.cloudstream3.ui.library

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.databinding.ItemMyReflixContinueWatchingBinding
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage

class LibraryContinueWatchingAdapter(
    private val onPlay: (SearchResponse) -> Unit,
    private val onInfo: (SearchResponse) -> Unit,
    private val onMore: (SearchResponse, android.view.View) -> Unit,
) : ListAdapter<SearchResponse, LibraryContinueWatchingAdapter.VH>(DIFF) {

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<SearchResponse>() {
            override fun areItemsTheSame(oldItem: SearchResponse, newItem: SearchResponse): Boolean {
                return oldItem.id == newItem.id && oldItem.apiName == newItem.apiName
            }

            override fun areContentsTheSame(oldItem: SearchResponse, newItem: SearchResponse): Boolean {
                return oldItem.id == newItem.id &&
                    oldItem.name == newItem.name &&
                    oldItem.posterUrl == newItem.posterUrl
            }
        }
    }

    inner class VH(val binding: ItemMyReflixContinueWatchingBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemMyReflixContinueWatchingBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position) ?: return
        val binding = holder.binding

        binding.continuePoster.loadImage(item.posterUrl)

        val posDur = (item as? DataStoreHelper.ResumeWatchingResult)?.watchPos
        val progress = if (posDur != null && posDur.duration > 0) {
            ((posDur.position * 1000L) / posDur.duration).toInt().coerceIn(0, 1000)
        } else 0
        binding.continueProgress.max = 1000
        binding.continueProgress.progress = progress
        binding.continueCompletedBadge.isVisible = progress >= 900

        binding.root.setOnClickListener { onPlay(item) }
        binding.continuePlay.setOnClickListener { onPlay(item) }
        binding.continueInfo.setOnClickListener { onInfo(item) }
        binding.continueMore.setOnClickListener { v -> onMore(item, v) }
    }
}
