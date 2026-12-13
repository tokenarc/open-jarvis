package com.openjarvis.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openjarvis.R
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.graphify.nodes.AppNode
import com.openjarvis.graphify.nodes.ContactNode
import com.openjarvis.graphify.nodes.ProviderNode
import com.openjarvis.ui.theme.CairoFontFamily
import com.openjarvis.ui.theme.JetBrainsMonoFamily
import com.openjarvis.ui.theme.VoidColor
import kotlinx.coroutines.flow.first

@Composable
fun MemoryInsightCard(
    graphifyRepo: GraphifyRepository,
    modifier: Modifier = Modifier
) {
    var patternCount by remember { mutableIntStateOf(0) }
    var topApp by remember { mutableStateOf<AppNode?>(null) }
    var topContact by remember { mutableStateOf<ContactNode?>(null) }
    var topProvider by remember { mutableStateOf<ProviderNode?>(null) }

    LaunchedEffect(Unit) {
        runCatching {
            patternCount = graphifyRepo.getActivePatternCountFlow().first()
            topApp = graphifyRepo.getTopAppsFlow(1).first().firstOrNull()
            topContact = graphifyRepo.getTopContactFlow().first().firstOrNull()
            topProvider = graphifyRepo.getTopProviderFlow().first().firstOrNull()
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = VoidColor.GlassSurface,
        border = BorderStroke(1.dp, VoidColor.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.memory_insights),
                style = TextStyle(
                    fontFamily = CairoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = VoidColor.Cyan
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                InsightItem(
                    label = stringResource(R.string.patterns),
                    value = patternCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                InsightItem(
                    label = stringResource(R.string.top_app),
                    value = topApp?.label ?: "-",
                    modifier = Modifier.weight(1f)
                )
                InsightItem(
                    label = stringResource(R.string.contact),
                    value = topContact?.name ?: "-",
                    modifier = Modifier.weight(1f)
                )
                InsightItem(
                    label = stringResource(R.string.provider),
                    value = topProvider?.providerName ?: "-",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun InsightItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = VoidColor.TextPrimary
            )
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = CairoFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                color = VoidColor.TextDisabled
            )
        )
    }
}