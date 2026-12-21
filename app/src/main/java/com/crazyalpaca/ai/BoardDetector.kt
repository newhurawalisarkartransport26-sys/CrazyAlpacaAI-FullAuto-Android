
package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlin.math.roundToInt

class BoardDetector {
    // Reuse large scan buffers between frames to avoid allocating several MB
    // of pixel, mask and flood-fill arrays on every live recognition pass.
    private var pixelBuffer = IntArray(0)
    private var maskBuffer = ByteArray(0)
    private var queueBuffer = IntArray(0)

    data class BoardCell(
        val row: Int,
        val column: Int,
        val bounds: Rect,
        val image: Bitmap
    )

    data class BoardRegion(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val rows: Int,
        val columns: Int
    )

    fun detectCells(
        screenshot: Bitmap,
        region: BoardRegion
    ): List<BoardCell> {

        require(region.rows > 0)
        require(region.columns > 0)

        require(
            region.left >= 0f &&
            region.top >= 0f &&
            region.right <= 1f &&
            region.bottom <= 1f &&
            region.left < region.right &&
            region.top < region.bottom
        )

        val boardLeft =
            (screenshot.width * region.left).roundToInt()

        val boardTop =
            (screenshot.height * region.top).roundToInt()

        val boardRight =
            (screenshot.width * region.right).roundToInt()

        val boardBottom =
            (screenshot.height * region.bottom).roundToInt()

        val cellWidth =
            (boardRight - boardLeft).toFloat() /
                region.columns

        val cellHeight =
            (boardBottom - boardTop).toFloat() /
                region.rows

        val cells = mutableListOf<BoardCell>()

        for (row in 0 until region.rows) {
            for (column in 0 until region.columns) {

                val left = (
                    boardLeft + column * cellWidth
                ).roundToInt()

                val top = (
                    boardTop + row * cellHeight
                ).roundToInt()

                val right = (
                    boardLeft + (column + 1) * cellWidth
                ).roundToInt()

                val bottom = (
                    boardTop + (row + 1) * cellHeight
                ).roundToInt()

                val bounds = Rect(
                    left,
                    top,
                    right,
                    bottom
                )

                val image = Bitmap.createBitmap(
                    screenshot,
                    left,
                    top,
                    bounds.width(),
                    bounds.height()
                )

                cells.add(
                    BoardCell(
                        row,
                        column,
                        bounds,
                        image
                    )
                )
            }
        }

        return cells
    }

    fun releaseCells(cells: List<BoardCell>) {
        cells.forEach {
            if (!it.image.isRecycled) {
                it.image.recycle()
            }
        }
    }
    /**
     * Detects the exposed tile faces directly instead of assuming a rectangular
     * grid. The WePlay board is layered and staggered, so grid-cell tapping is wrong.
     */
    fun detectVisibleTiles(screenshot: Bitmap): List<BoardCell> =
        detectTilesInRegion(screenshot, 0.18f, 0.78f)

    /**
     * The order icon is shown in the upper-right order panel. Its crop is
     * deliberately tight so the multiplier text and panel border do not
     * contaminate the tile identity descriptor.
     */
    fun detectOrderTile(screenshot: Bitmap): BoardCell? {
        val left = (screenshot.width * 0.79f).roundToInt().coerceIn(0, screenshot.width - 1)
        val top = (screenshot.height * 0.105f).roundToInt().coerceIn(0, screenshot.height - 1)
        val right = (screenshot.width * 0.88f).roundToInt().coerceIn(left + 1, screenshot.width)
        val bottom = (screenshot.height * 0.155f).roundToInt().coerceIn(top + 1, screenshot.height)
        if (right - left < 12 || bottom - top < 12) return null
        val image = Bitmap.createBitmap(screenshot, left, top, right - left, bottom - top)
        return BoardCell(-1, -1, Rect(left, top, right, bottom), image)
    }

    /**
     * Distinguish a genuinely empty rack from a failed tray crop. The wood
     * frame remains visible around empty slots, even when no tile faces exist.
     */
    fun isTrayVisible(screenshot: Bitmap): Boolean {
        val left = (screenshot.width * 0.08f).toInt()
        val right = (screenshot.width * 0.92f).toInt()
        val top = (screenshot.height * 0.800f).toInt()
        val bottom = (screenshot.height * 0.875f).toInt()
        if (right <= left || bottom <= top) return false
        var wood = 0
        var sampled = 0
        val stepX = ((right - left) / 70).coerceAtLeast(1)
        val stepY = ((bottom - top) / 24).coerceAtLeast(1)
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val color = screenshot.getPixel(x, y)
                val r = Color.red(color)
                val g = Color.green(color)
                val bl = Color.blue(color)
                if (r in 55..190 && g in 25..125 && bl < 100 &&
                    r > g * 1.15f && g > bl * 1.10f) wood++
                sampled++
                x += stepX
            }
            y += stepY
        }
        return sampled > 0 && wood.toFloat() / sampled >= 0.025f
    }

    fun detectTrayTiles(screenshot: Bitmap): List<BoardCell> {
        // Read each of the seven tray slots independently. A connected-component
        // pass can merge touching cream faces into one oversized component.
        val width = screenshot.width
        val height = screenshot.height
        // Calibrated against the seven evenly spaced rack cards on the
        //  portrait game screen. Wider crops include the full artwork while
        //  keeping neighbouring slots separate.
        val centers = (0 until 7).map { 0.180f + it * 0.1067f }
        val cropW = (width * 0.098f).roundToInt().coerceAtLeast(32)
        val cropH = (height * 0.055f).roundToInt().coerceAtLeast(32)
        // On the current portrait game layout the rack cards are centred
        // around 83.5% of screen height. The old 80.4% crop sampled their
        // upper border instead of the tile artwork, losing tray matches.
        val centerY = (height * 0.835f).roundToInt()
        val result = mutableListOf<BoardCell>()
        centers.forEachIndexed { index, ratio ->
            val cx = (width * ratio).roundToInt()
            val left = (cx - cropW / 2).coerceIn(0, width - cropW)
            val top = (centerY - cropH / 2).coerceIn(0, height - cropH)
            val crop = Bitmap.createBitmap(screenshot, left, top, cropW, cropH)
            var facePixels = 0
            var purplePixels = 0
            var total = 0
            val stepX = (cropW / 18).coerceAtLeast(1)
            val stepY = (cropH / 18).coerceAtLeast(1)
            var y = 0
            while (y < cropH) {
                var x = 0
                while (x < cropW) {
                    val color = crop.getPixel(x, y)
                    val r = Color.red(color)
                    val g = Color.green(color)
                    val b = Color.blue(color)
                    if ((r > 185 && g > 172 && b > 118 &&
                            r >= g * 0.78f && g >= b * 0.60f) ||
                        (r > 205 && g > 198 && b > 178)
                    ) facePixels++
                    // Compute only the purple-range predicate needed here.
                    // Avoid allocating an HSV FloatArray for every sampled pixel.
                    val maxChannel = maxOf(r, g, b)
                    val minChannel = minOf(r, g, b)
                    val delta = maxChannel - minChannel
                    if (delta > 0 && maxChannel > 76) {
                        val hue = when {
                            maxChannel == r -> 60f * (((g - b).toFloat() / delta) % 6f)
                            maxChannel == g -> 60f * (((b - r).toFloat() / delta) + 2f)
                            else -> 60f * (((r - g).toFloat() / delta) + 4f)
                        }.let { if (it < 0f) it + 360f else it }
                        val saturation = delta.toFloat() / maxChannel
                        if (hue in 245f..315f && saturation > 0.30f) purplePixels++
                    }
                    total++
                    x += stepX
                }
                y += stepY
            }
            // Purple diamond cards have a tinted face and can fail the warm-cream
            // test. Count their purple artwork as a valid occupied tray slot too.
            if (total > 0 && (facePixels.toFloat() / total >= 0.12f ||
                    purplePixels.toFloat() / total >= 0.035f)) {
                result.add(BoardCell(index, 0, Rect(left, top, left + cropW, top + cropH), crop))
            } else {
                crop.recycle()
            }
        }
        return result
    }

    private fun detectTilesInRegion(
        screenshot: Bitmap,
        topRatio: Float,
        bottomRatio: Float
    ): List<BoardCell> {
        val scale = minOf(
            screenshot.width / 1080f,
            screenshot.height / 2400f
        ).coerceAtLeast(0.35f)

        val left = (screenshot.width * 0.10f).roundToInt().coerceAtLeast(0)
        val top = (screenshot.height * topRatio).roundToInt().coerceAtLeast(0)
        val right = (screenshot.width * 0.90f).roundToInt().coerceAtMost(screenshot.width)
        val bottom = (screenshot.height * bottomRatio).roundToInt().coerceAtMost(screenshot.height)
        val regionWidth = right - left
        val regionHeight = bottom - top
        if (regionWidth < 100 || regionHeight < 100) return emptyList()

        val pixelCount = regionWidth * regionHeight
        if (pixelBuffer.size < pixelCount) pixelBuffer = IntArray(pixelCount)
        val pixels = pixelBuffer
        screenshot.getPixels(pixels, 0, regionWidth, left, top, regionWidth, regionHeight)

        // Half-resolution connected components keep this fast enough for live scanning.
        val sampleWidth = (regionWidth + 1) / 2
        val sampleHeight = (regionHeight + 1) / 2
        val maskSize = sampleWidth * sampleHeight
        if (maskBuffer.size < maskSize) maskBuffer = ByteArray(maskSize)
        val mask = maskBuffer
        mask.fill(0, 0, maskSize)
        for (sy in 0 until sampleHeight) {
            for (sx in 0 until sampleWidth) {
                var faceVotes = 0
                for (dy in 0..1) {
                    for (dx in 0..1) {
                        val px = sx * 2 + dx
                        val py = sy * 2 + dy
                        if (px >= regionWidth || py >= regionHeight) continue
                        val color = pixels[py * regionWidth + px]
                        val red = Color.red(color)
                        val green = Color.green(color)
                        val blue = Color.blue(color)
                        // Tile faces vary from warm cream to pale grey/yellow.
                        // Require a majority of the 2x2 sample to be face-coloured
                        // so one bright border pixel cannot join neighbouring cards.
                        val warmCream = red > FACE_RED_MIN && green > FACE_GREEN_MIN &&
                            blue > FACE_BLUE_MIN && red >= green * 0.78f &&
                            green >= blue * 0.60f
                        val paleNeutral = red > 168 && green > 162 && blue > 148 &&
                            maxOf(red, green, blue) - minOf(red, green, blue) < 62
                        val paleHighlight = red > 205 && green > 198 && blue > 178
                        if (warmCream || paleNeutral || paleHighlight) faceVotes++
                    }
                }
                if (faceVotes >= 2) mask[sy * sampleWidth + sx] = 1
            }
        }

        if (queueBuffer.size < maskSize) queueBuffer = IntArray(maskSize)
        val queue = queueBuffer
        val detected = mutableListOf<BoardCell>()
        var componentId = 0

        for (start in 0 until maskSize) {
            if (mask[start].toInt() == 0) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            mask[start] = 0

            var minX = sampleWidth
            var minY = sampleHeight
            var maxX = -1
            var maxY = -1

            while (head < tail) {
                val current = queue[head++]
                val x = current % sampleWidth
                val y = current / sampleWidth
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y

                if (x > 0) {
                    val n = current - 1
                    if (mask[n].toInt() != 0) { mask[n] = 0; queue[tail++] = n }
                }
                if (x + 1 < sampleWidth) {
                    val n = current + 1
                    if (mask[n].toInt() != 0) { mask[n] = 0; queue[tail++] = n }
                }
                if (y > 0) {
                    val n = current - sampleWidth
                    if (mask[n].toInt() != 0) { mask[n] = 0; queue[tail++] = n }
                }
                if (y + 1 < sampleHeight) {
                    val n = current + sampleWidth
                    if (mask[n].toInt() != 0) { mask[n] = 0; queue[tail++] = n }
                }
            }

            val faceLeft = left + minX * 2
            val faceTop = top + minY * 2
            val faceRight = (left + (maxX + 1) * 2).coerceAtMost(right)
            val faceBottom = (top + (maxY + 1) * 2).coerceAtMost(bottom)
            val faceWidth = faceRight - faceLeft
            val faceHeight = faceBottom - faceTop
            val minDimension = (80f * scale).roundToInt()
            val maxDimension = (130f * scale).roundToInt()
            val minArea = (500f * scale * scale).roundToInt()

            val componentBoundsArea = (maxX - minX + 1) * (maxY - minY + 1)
            if (tail < minArea ||
                faceWidth < minDimension || faceHeight < minDimension ||
                faceWidth > maxDimension || faceHeight > maxDimension ||
                !VisibleFacePolicy.isPlausible(
                    faceWidth, faceHeight, tail, componentBoundsArea
                )
            ) continue

            val face = Bitmap.createBitmap(
                screenshot, faceLeft, faceTop, faceWidth, faceHeight
            )
            // IMPORTANT: tap coordinates must be the centre of the detected
            // face itself. Extending bounds below the face shifts the tap into
            // the gap/next layer and can make an apparently valid move miss.
            val bounds = Rect(faceLeft, faceTop, faceRight, faceBottom)
            detected.add(BoardCell(componentId++, 0, bounds, face))
        }

        return detected.sortedWith(
            compareBy<BoardCell> { it.bounds.top }.thenBy { it.bounds.left }
        ).mapIndexed { index, cell ->
            cell.copy(row = index, column = 0)
        }
    }

    companion object {
        private const val FACE_RED_MIN = 182
        private const val FACE_GREEN_MIN = 172
        private const val FACE_BLUE_MIN = 118
    }

}
