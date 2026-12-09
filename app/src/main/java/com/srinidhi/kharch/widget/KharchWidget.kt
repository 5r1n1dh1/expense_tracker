package com.srinidhi.kharch.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.srinidhi.kharch.MainActivity
import com.srinidhi.kharch.core.model.Money
import com.srinidhi.kharch.core.model.YearMonth
import com.srinidhi.kharch.core.money.InrFormatter
import com.srinidhi.kharch.core.time.Clock
import com.srinidhi.kharch.data.local.ExpenseDao
import com.srinidhi.kharch.domain.widget.ExpenseDomain
import com.srinidhi.kharch.domain.widget.WidgetSummary
import com.srinidhi.kharch.domain.widget.aggregateWidgetSummary
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.flow.firstOrNull

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun expenseDao(): ExpenseDao
    fun clock(): Clock
}

class KharchWidget : GlanceAppWidget() {

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val summary = loadSummary(context)
        provideContent {
            WidgetContent(summary = summary)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun loadSummary(context: Context): WidgetSummary {
        return try {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                WidgetEntryPoint::class.java,
            )
            val clock = entryPoint.clock()
            val today = clock.today()
            val month = YearMonth.of(today.year, today.monthValue)
            val entities = entryPoint.expenseDao().observeAllLive().firstOrNull().orEmpty()
            val domainRows = entities.map { row ->
                val date = LocalDate.ofEpochDay(row.dateEpochDay)
                ExpenseDomain(
                    id = row.id,
                    amountPaise = row.amountPaise,
                    kind = row.kind,
                    yearMonth = YearMonth.of(date.year, date.monthValue),
                    dayOfMonth = date.dayOfMonth,
                    categoryId = row.categoryId,
                )
            }
            aggregateWidgetSummary(domainRows, clock, month)
        } catch (_: Exception) {
            val today = LocalDate.now()
            WidgetSummary(
                monthYear = YearMonth.of(today.year, today.monthValue),
                netPaise = 0L,
                todayPaise = 0L,
                sparkline = List(7) { 0L },
                topCategoryNames = emptyList(),
                isSynced = true,
            )
        }
    }
}

@Composable
private fun WidgetContent(summary: WidgetSummary) {
    val cardBg = ColorProvider(
        day = ComposeColor(0xECEEF2FF),
        night = ComposeColor(0xE8141A30),
    )
    val primaryText = ColorProvider(
        day = ComposeColor(0xFF101528),
        night = ComposeColor(0xFFF4F6FF),
    )
    val secondaryText = ColorProvider(
        day = ComposeColor(0xFF4A526D),
        night = ComposeColor(0xFFB3BCD8),
    )
    val accentBg = ColorProvider(
        day = ComposeColor(0xFF4F5BFF),
        night = ComposeColor(0xFF6B77FF),
    )
    val barColor = ColorProvider(
        day = ComposeColor(0x884F5BFF),
        night = ComposeColor(0x998C96FF),
    )
    val onAccent = ColorProvider(
        day = ComposeColor.White,
        night = ComposeColor.White,
    )

    val monthName = Month.of(summary.monthYear.month)
        .getDisplayName(JavaTextStyle.SHORT, Locale.ENGLISH)

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(cardBg)
            .clickable(actionStartActivity<MainActivity>())
            .padding(16.dp),
    ) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = "Kharch · $monthName",
                        style = TextStyle(
                            color = secondaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = InrFormatter.Default.format(Money(summary.netPaise)),
                        style = TextStyle(
                            color = primaryText,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
                Box(
                    modifier = GlanceModifier
                        .size(40.dp)
                        .cornerRadius(20.dp)
                        .background(accentBg)
                        .clickable(actionStartActivity<QuickAddActivity>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "+",
                        style = TextStyle(
                            color = onAccent,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(8.dp))

            Text(
                text = "Today: ${InrFormatter.Default.format(Money(summary.todayPaise))}",
                style = TextStyle(
                    color = secondaryText,
                    fontSize = 12.sp,
                ),
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            val peak = (summary.sparkline.maxOfOrNull { abs(it) } ?: 0L).coerceAtLeast(1L)
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(26.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                summary.sparkline.forEachIndexed { index, value ->
                    val ratio = (abs(value).toFloat() / peak.toFloat()).coerceIn(0.15f, 1f)
                    val barHeight = (24f * ratio).dp
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .height(barHeight)
                            .cornerRadius(4.dp)
                            .background(barColor),
                    ) {}
                    if (index < summary.sparkline.lastIndex) {
                        Spacer(modifier = GlanceModifier.width(4.dp))
                    }
                }
            }
        }
    }
}
