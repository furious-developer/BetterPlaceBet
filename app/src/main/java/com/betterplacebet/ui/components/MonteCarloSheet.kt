package com.betterplacebet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.betterplacebet.domain.model.MonteCarloReport
import com.betterplacebet.ui.theme.TerminalColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonteCarloStatsSheet(
    report: MonteCarloReport,
    onDismiss: () -> Unit
) {
    val sigColor = when {
        (report.clvPValue ?: 1.0) < 0.05 && (report.avgClvPercent ?: 0.0) > 0 -> TerminalColors.EvGreen
        (report.avgClvPercent ?: 0.0) > 0 -> TerminalColors.MarginalAmber
        else -> TerminalColors.NegRed
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = TerminalColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader("STATISTIKA VJEŠTINE I MONTE CARLO", "1.000 simuliranih putanja · Sljedećih 250 oklada uz tvoj Kelly limit")

            // Statistical Significance Card
            TerminalCard(containerColor = TerminalColors.SurfaceElevated, borderColor = sigColor.copy(alpha = 0.6f)) {
                TerminalBadge(report.skillVerdict, sigColor, sigColor.copy(alpha = 0.16f))
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("CLV SAMPLE", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                        TabularText("${report.sampleSize} bets", fontSize = 14.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Z-SCORE", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                        TabularText(
                            report.clvZScore?.let { String.format(Locale.US, "%.2f", it) } ?: "—",
                            fontSize = 14.sp,
                            color = TerminalColors.SharpCyan
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("P-VALUE (SKILL)", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                        TabularText(
                            report.clvPValue?.let { String.format(Locale.US, "%.4f", it) } ?: "—",
                            fontSize = 14.sp,
                            color = sigColor
                        )
                    }
                }
                if (report.brierScore != null && report.calibrationSampleSize > 0) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = TerminalColors.Divider)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("BRIER CALIBRATION (${report.calibrationSampleSize})", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                            val brier = report.brierScore
                            TabularText(
                                String.format(Locale.US, "%.4f", brier),
                                fontSize = 13.sp,
                                color = if (brier < 0.22) TerminalColors.EvGreen else if (brier < 0.25) TerminalColors.SharpCyan else TerminalColors.MarginalAmber
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("LOG-LOSS (LOWER = BETTER)", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                            TabularText(
                                report.logLoss?.let { String.format(Locale.US, "%.4f", it) } ?: "—",
                                fontSize = 13.sp,
                                color = TerminalColors.TextPrimary
                            )
                        }
                    }
                }
            }

            // Monte Carlo Fan Chart (p5, Median, p95)
            TerminalCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("250-BET BANKROLL FAN (1,000 SIMS)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.TextSecondary)
                    Text(
                        "Edge ${String.format(Locale.US, "%.1f", report.simulatedEdgePercent)}% @ ${formatOdds(report.simulatedAvgOdds)}",
                        fontSize = 10.sp,
                        color = TerminalColors.SharpCyan
                    )
                }
                Spacer(Modifier.height(6.dp))
                MonteCarloFanChart(
                    p5Curve = report.p5Curve,
                    medianCurve = report.medianCurve,
                    p95Curve = report.p95Curve,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(125.dp)
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("┄ 95th Pct: ${formatEur(report.p95BankrollEur)}", fontSize = 10.sp, color = TerminalColors.EvGreen)
                    Text("● Median: ${formatEur(report.medianEndingBankrollEur)}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TerminalColors.SharpCyan)
                    Text("┄ 5th Pct: ${formatEur(report.p5BankrollEur)}", fontSize = 10.sp, color = TerminalColors.NegRed)
                }

                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = TerminalColors.Divider)

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("RISK OF RUIN (≥50% DD)", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                        TabularText(
                            text = "${String.format(Locale.US, "%.1f", report.riskOfRuinPercent)}%",
                            fontSize = 16.sp,
                            color = if (report.riskOfRuinPercent <= 2.0) TerminalColors.EvGreen else if (report.riskOfRuinPercent <= 10.0) TerminalColors.MarginalAmber else TerminalColors.NegRed
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("EXPECTED MAX DRAWDOWN", fontSize = 9.sp, color = TerminalColors.TextSecondary)
                        TabularText(
                            text = "-${String.format(Locale.US, "%.1f", report.expectedMaxDrawdownPercent)}%",
                            fontSize = 16.sp,
                            color = TerminalColors.MarginalAmber
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonteCarloFanChart(
    p5Curve: List<Double>,
    medianCurve: List<Double>,
    p95Curve: List<Double>,
    modifier: Modifier = Modifier
) {
    val all = p5Curve + medianCurve + p95Curve
    val minV = (all.minOrNull() ?: 0.0) * 0.92
    val maxV = (all.maxOrNull() ?: 1000.0) * 1.05
    val range = (maxV - minV).coerceAtLeast(1.0)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(TerminalColors.Bg)
            .border(0.6.dp, TerminalColors.Divider, RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            fun yFor(v: Double): Float = h - (((v - minV) / range).toFloat() * h)

            fun buildPath(pts: List<Double>): Path {
                val p = Path()
                val step = if (pts.size > 1) w / (pts.size - 1).toFloat() else w
                pts.forEachIndexed { idx, v ->
                    val x = idx * step
                    val y = yFor(v)
                    if (idx == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                return p
            }

            val dashed = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
            drawPath(buildPath(p95Curve), TerminalColors.EvGreen, style = Stroke(2.4f, pathEffect = dashed))
            drawPath(buildPath(p5Curve), TerminalColors.NegRed, style = Stroke(2.4f, pathEffect = dashed))
            drawPath(buildPath(medianCurve), TerminalColors.SharpCyan, style = Stroke(3.8f, cap = StrokeCap.Round))
        }
    }
}
