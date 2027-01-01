@file:Suppress("FunctionNaming")

package org.apagar.shared.presentation.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.apagar.shared.presentation.ui.theme.ChatActionBlue
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.resources.Res
import org.apagar.shared.resources.tweet_heart
import org.apagar.shared.resources.tweet_reply
import org.apagar.shared.resources.tweet_repost
import org.apagar.shared.resources.tweet_views
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

internal data class Tweet(
    val avatar: DrawableResource,
    val handle: String,
    val age: String,
    val text: String,
    val stats: TweetStats,
)

internal data class TweetStats(val replies: String, val reposts: String, val likes: String, val views: String)

private const val HEART = 0xFFFF8CB1

@Composable
internal fun TweetCard(tweet: Tweet, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        color = ChatActionBlue,
        contentColor = HeroCream,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            TweetAuthor(tweet)
            Text(
                text = tweet.text,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp).verticalScroll(rememberScrollState()),
                fontSize = 16.sp,
                lineHeight = 22.sp,
                letterSpacing = 0.sp,
            )
            HorizontalDivider(color = HeroIceBlue.copy(alpha = 0.25f))
            TweetMetrics(tweet.stats)
        }
    }
}

@Composable
private fun TweetAuthor(tweet: Tweet) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Image(
            painterResource(tweet.avatar),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(42.dp).clip(CircleShape),
        )
        Column(Modifier.weight(1f)) {
            Text(tweet.handle, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 19.sp)
            Text("${tweet.age}", color = HeroIceBlue, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun TweetMetrics(stats: TweetStats) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Metric(Res.drawable.tweet_reply, "Respuestas", stats.replies)
        Metric(Res.drawable.tweet_repost, "Reposts", stats.reposts)
        Metric(Res.drawable.tweet_heart, "Me gusta", stats.likes, Color(HEART))
        Metric(Res.drawable.tweet_views, "Visualizaciones", stats.views)
    }
}

@Composable
private fun Metric(icon: DrawableResource, label: String, value: String, color: Color = HeroIceBlue) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(17.dp), tint = color)
        Text(value, color = color, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp)
    }
}
