// Modified 2026-12-02: Android media backgrounds.
// SPDX-License-Identifier: GPL-3.0-only

package com.zyfzsi.ninebotdash.renderer

internal data class BackgroundCrop(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Cover viewport without stretching; the canvas clips overflow and native instrument keepouts. */
internal fun backgroundCrop(sourceWidth: Int, sourceHeight: Int, width: Float, height: Float, showWhole: Boolean = false): BackgroundCrop {
    require(sourceWidth > 0 && sourceHeight > 0 && width > 0 && height > 0)
    val scaleX = width / sourceWidth
    val scaleY = height / sourceHeight
    val scale = if (showWhole) minOf(scaleX, scaleY) else maxOf(scaleX, scaleY)
    val w = sourceWidth * scale
    val h = sourceHeight * scale
    val left = (width - w) * 0.5f
    val top = (height - h) * 0.5f
    return BackgroundCrop(left, top, left + w, top + h)
}

/** Find an unobstructed placement with maximum image scale ("显示全图"), preserving instrument overlays. */
internal fun wholeBackgroundCrop(sourceWidth: Int, sourceHeight: Int, profile: DashScreenProfile): BackgroundCrop {
    val left = profile.leftInset
    val right = profile.width - profile.rightInset
    val top = profile.topInset
    val bottom = profile.height - profile.bottomInset
    if (right <= left || bottom <= top) return BackgroundCrop(0f, 0f, 0f, 0f)
    val keepouts = listOfNotNull(profile.floatingKeepout) + profile.extraKeepouts
    val xs = (listOf(left, right) + keepouts.flatMap { listOf(it.minX, it.maxX) })
        .filter { it in left..right }.distinct().sorted()
    val ys = (listOf(top, bottom) + keepouts.flatMap { listOf(it.minY, it.maxY) })
        .filter { it in top..bottom }.distinct().sorted()
    var best = BackgroundCrop(0f, 0f, 0f, 0f)
    var bestScale = 0.0
    var bestCenterDistance = Double.POSITIVE_INFINITY
    for (i in xs.indices) for (j in i + 1 until xs.size) {
        for (k in ys.indices) for (l in k + 1 until ys.size) {
            val x0 = xs[i]; val x1 = xs[j]; val y0 = ys[k]; val y1 = ys[l]
            if (keepouts.any { it.width > 0 && it.height > 0 && x0 < it.maxX && x1 > it.minX && y0 < it.maxY && y1 > it.minY }) continue
            val s = minOf((x1 - x0) / sourceWidth, (y1 - y0) / sourceHeight)
            val dx = (x0 + x1 - left - right) * 0.5
            val dy = (y0 + y1 - top - bottom) * 0.5
            val distance = dx * dx + dy * dy
            if (s > bestScale || s == bestScale && distance < bestCenterDistance) {
                val crop = backgroundCrop(sourceWidth, sourceHeight, (x1-x0).toFloat(), (y1-y0).toFloat(), showWhole = true)
                best = BackgroundCrop(x0.toFloat() + crop.left, y0.toFloat() + crop.top,
                    x0.toFloat() + crop.right, y0.toFloat() + crop.bottom)
                bestScale = s
                bestCenterDistance = distance
            }
        }
    }
    return best
}
