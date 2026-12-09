package com.srinidhi.kharch.ui.expenses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.srinidhi.kharch.R
import com.srinidhi.kharch.core.model.Category
import com.srinidhi.kharch.core.model.Expense
import com.srinidhi.kharch.core.money.InrFormatter
import com.srinidhi.kharch.ui.components.CategoryIconChip
import com.srinidhi.kharch.ui.components.GlassCard
import com.srinidhi.kharch.ui.theme.GlassShape
import com.srinidhi.kharch.ui.theme.GlassTier
import com.srinidhi.kharch.ui.theme.KharchType
import com.srinidhi.kharch.ui.theme.currentGlassTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

fun expenseRowTag(expenseId: String): String = "expense-row-$expenseId"

const val EXPENSE_ROW_AMOUNT_TAG: String = "expense-row-amount"

const val EXPENSE_ROW_REFUND_BADGE_TAG: String = "expense-row-refund-badge"

private val ROW_DATE_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

@Composable
fun ExpenseRow(
    expense: Expense,
    modifier: Modifier = Modifier,
    category: Category? = null,
    onClick: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val glass = currentGlassTheme()
    val dateLabel = LocalDate.ofEpochDay(expense.dateEpochDay).format(ROW_DATE_FORMAT)
    val subtitle = buildString {
        append(dateLabel)
        if (category != null) {
            append(" · ")
            append(category.name)
        }
        val noteText = expense.note?.trim()
        if (!noteText.isNullOrEmpty()) {
            append(" · ")
            append(noteText)
        }
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag(expenseRowTag(expense.id))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        tier = GlassTier.Regular,
        shape = GlassShape.card,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (category != null) {
                CategoryIconChip(
                    iconKey = category.iconKey,
                    colorToken = category.colorToken,
                    chipSize = 38,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = expense.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = glass.colors.onPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = KharchType.caption,
                    color = glass.colors.onSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = InrFormatter.Default.format(expense.money),
                    style = KharchType.amountRow,
                    color = if (expense.isRefund) glass.colors.credit else glass.colors.onPrimary,
                    modifier = Modifier.testTag(EXPENSE_ROW_AMOUNT_TAG),
                )
                if (expense.isRefund) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = REFUND_GLYPH,
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.colors.credit,
                            modifier = Modifier.testTag(EXPENSE_ROW_REFUND_BADGE_TAG),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = REFUND_LABEL,
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.colors.credit,
                        )
                    }
                }
            }
            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = "Delete expense",
                        tint = glass.colors.onSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private const val REFUND_GLYPH: String = "↩"

private const val REFUND_LABEL: String = "refund"
