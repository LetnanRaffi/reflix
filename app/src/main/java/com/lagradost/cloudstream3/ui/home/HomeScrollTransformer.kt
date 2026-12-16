package com.lagradost.cloudstream3.ui.home

import android.view.View
import androidx.viewpager2.widget.ViewPager2

class HomeScrollTransformer : ViewPager2.PageTransformer {
    override fun transformPage(page: View, position: Float) {
        // Only use parallax translation; no alpha/scale to prevent ghosting/overlap.
        page.translationX = -position * page.width / 2f
    }
}