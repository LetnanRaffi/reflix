package com.lagradost.cloudstream3.ui.home

import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.isGone
import androidx.palette.graphics.Palette
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.databinding.HomeScrollViewBinding
import com.lagradost.cloudstream3.databinding.HomeScrollViewTvBinding
import com.lagradost.cloudstream3.ui.BaseDiffCallback
import com.lagradost.cloudstream3.ui.NoStateAdapter
import com.lagradost.cloudstream3.ui.ViewHolderState
import com.lagradost.cloudstream3.ui.result.ResultFragment.bindLogo
import com.lagradost.cloudstream3.ui.settings.Globals.EMULATOR
import com.lagradost.cloudstream3.ui.settings.Globals.TV
import com.lagradost.cloudstream3.ui.settings.Globals.isLayout
import com.lagradost.cloudstream3.utils.AppContextUtils.html
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage

class HomeScrollAdapter(
    val callback: ((View, Int, LoadResponse) -> Unit),
    val onImageLoaded: (() -> Unit)? = null,
    val onPaletteColor: ((Int) -> Unit)? = null,
) : NoStateAdapter<LoadResponse>(diffCallback = BaseDiffCallback(itemSame = { a, b ->
    a.uniqueUrl == b.uniqueUrl && a.name == b.name
})) {
    var hasMoreItems: Boolean = false

    override fun onCreateContent(parent: ViewGroup): ViewHolderState<Any> {
        val inflater = LayoutInflater.from(parent.context)
        val binding = if (isLayout(TV or EMULATOR)) {
            HomeScrollViewTvBinding.inflate(inflater, parent, false)
        } else {
            HomeScrollViewBinding.inflate(inflater, parent, false).apply {
                homeScrollPreview.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                    (v as? ImageView)?.let { applyTopCropMatrix(it) }
                }
            }
        }

        return ViewHolderState(binding)
    }

    override fun onClearView(holder: ViewHolderState<Any>) {
        when (val binding = holder.view) {
            is HomeScrollViewBinding -> {
                clearImage(binding.homeScrollPreview)
            }

            is HomeScrollViewTvBinding -> {
                clearImage(binding.homeScrollPreview)
            }
        }
    }

    private fun applyTopCropMatrix(imageView: ImageView) {
        val drawable = imageView.drawable ?: return
        val viewWidth = imageView.width.toFloat()
        val viewHeight = imageView.height.toFloat()
        val dWidth = drawable.intrinsicWidth.toFloat()
        val dHeight = drawable.intrinsicHeight.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f || dWidth <= 0f || dHeight <= 0f) return

        val scale = maxOf(viewWidth / dWidth, viewHeight / dHeight)
        val dx = (viewWidth - dWidth * scale) * 0.5f
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, 0f)
        }
        imageView.scaleType = ImageView.ScaleType.MATRIX
        imageView.imageMatrix = matrix
    }

    override fun onBindContent(
        holder: ViewHolderState<Any>,
        item: LoadResponse,
        position: Int,
    ) {
        val binding = holder.view

        when (binding) {
            is HomeScrollViewBinding -> {
                val posterUrl = item.posterUrl ?: item.backgroundPosterUrl
                binding.root.setOnClickListener { view ->
                    callback.invoke(view ?: return@setOnClickListener, position, item)
                }
                binding.homeScrollPreview.loadImage(posterUrl, builder = {
                    listener(
                        onSuccess = { _, result ->
                            binding.homeScrollPreview.post {
                                applyTopCropMatrix(binding.homeScrollPreview)
                            }
                            (binding.homeScrollPreview.drawable as? BitmapDrawable)?.bitmap?.let { bmp ->
                                Palette.from(bmp).generate { palette ->
                                    val moodColor = palette?.getDarkVibrantColor(0)
                                        ?.takeIf { it != 0 }
                                        ?: palette?.getDominantColor(0)?.takeIf { it != 0 }
                                    if (moodColor != null) {
                                        onPaletteColor?.invoke(moodColor)
                                    }
                                }
                            }
                            onImageLoaded?.invoke()
                        },
                        onError = { _, _ ->
                            onImageLoaded?.invoke()
                        }
                    )
                })
                binding.homeScrollPreviewTags.apply {
                    text = item.tags?.joinToString(" • ") ?: ""
                    isGone = item.tags.isNullOrEmpty()
                    maxLines = 2
                }
                binding.homeScrollPreviewTitle.text = item.name.html()

                bindLogo(
                    url = item.logoUrl,
                    headers = item.posterHeaders,
                    titleView = binding.homeScrollPreviewTitle,
                    logoView = binding.homePreviewLogo
                )
                // Avoid duplicate text title when the hero poster artwork already carries title art.
                if (item.logoUrl.isNullOrBlank() && !item.posterUrl.isNullOrBlank()) {
                    binding.homeScrollPreviewTitle.isGone = true
                }
            }

            is HomeScrollViewTvBinding -> {
                val posterUrl = item.backgroundPosterUrl ?: item.posterUrl
                binding.homeScrollPreview.isFocusable = false
                binding.homeScrollPreview.setOnClickListener { view ->
                    callback.invoke(view ?: return@setOnClickListener, position, item)
                }
                binding.homeScrollPreview.loadImage(posterUrl, builder = {
                    listener(
                        onSuccess = { _, _ ->
                            onImageLoaded?.invoke()
                        },
                        onError = { _, _ ->
                            onImageLoaded?.invoke()
                        }
                    )
                })
            }
        }
    }
}