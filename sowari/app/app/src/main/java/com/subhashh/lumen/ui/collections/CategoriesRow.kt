package com.subhashh.lumen.ui.collections

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subhashh.lumen.ai.CategoryCount
import com.subhashh.lumen.data.MediaItem
import com.subhashh.lumen.ui.components.pressable
import com.subhashh.lumen.ui.transition.CoverTransition
import com.subhashh.lumen.ui.transition.coverCell

/** Where a category tile goes: its id, or [UnsureKey] for the photos that fit no folder clearly. */
const val UnsureKey = "category:unsure"

fun categoryKey(id: String): String = "category:$id"

/**
 * The automatic folders, as a row of tiles: a photo from the folder, its name, how many photos
 * are in it. The last tile is «مش متأكد», the photos no folder claimed clearly, so nothing is
 * hidden: a photo is either in a folder the person can see, or waiting here to be looked at.
 *
 * A row of four, like People, and a short row keeps its tiles the same size as a full one.
 */
@Composable
internal fun CategoriesRow(
    categories: List<CategoryCount>,
    unsure: Int,
    coverOf: (Long) -> MediaItem?,
    coverTransition: CoverTransition,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    slots: Int = 4,
) {
    val onBackground = MaterialTheme.colorScheme.onBackground
    val tiles = ArrayList<Pair<String, CategoryCount?>>()
    for (c in categories) {
        if (tiles.size >= slots - if (unsure > 0) 1 else 0) break
        tiles.add(categoryKey(c.id) to c)
    }
    if (unsure > 0) tiles.add(UnsureKey to null)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.fillMaxWidth()) {
        for ((key, category) in tiles) {
            val cover = category?.let { coverOf(it.coverId) }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .pressable({ onOpen(key) }, pressedScale = 0.94f),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .coverCell(coverTransition, key),
                    contentAlignment = Alignment.Center,
                ) {
                    if (cover != null) Cover(cover)
                    else Text("؟", fontSize = 26.sp, color = onBackground.copy(alpha = 0.4f))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    category?.name ?: "مش متأكد",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    (category?.count ?: unsure).toString(),
                    fontSize = 12.sp,
                    color = onBackground.copy(alpha = 0.5f),
                )
            }
        }
        repeat(slots - tiles.size) { Spacer(Modifier.weight(1f)) }
    }
}
