package com.examforge.analytics.math;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnalyticsCalculatorTest {

    @Test
    void anl01_summarizeComputesAverageMedianHighLowAndPopulationStdDev() {
        List<BigDecimal> scores = List.of(
                new BigDecimal("40"),
                new BigDecimal("10"),
                new BigDecimal("20"),
                new BigDecimal("30"),
                new BigDecimal("20"));

        SummaryStats stats = AnalyticsCalculator.summarize(scores);

        assertThat(stats.average()).isEqualByComparingTo("24.00");
        assertThat(stats.median()).isEqualByComparingTo("20.00");
        assertThat(stats.highest()).isEqualByComparingTo("40.00");
        assertThat(stats.lowest()).isEqualByComparingTo("10.00");
        assertThat(stats.stdDev()).isEqualByComparingTo("10.20");

        // Even number of scores -> median is midpoint of two middle values
        SummaryStats evenStats = AnalyticsCalculator.summarize(
                List.of(new BigDecimal("10"), new BigDecimal("20"), new BigDecimal("30"), new BigDecimal("40")));
        assertThat(evenStats.average()).isEqualByComparingTo("25.00");
        assertThat(evenStats.median()).isEqualByComparingTo("25.00");
    }

    @Test
    void anl02_scoreDistributionBucketsPercentagesAndIncludes100InLastBin() {
        List<BigDecimal> percentages = List.of(
                new BigDecimal("0.00"),
                new BigDecimal("9.99"),
                new BigDecimal("10.00"),
                new BigDecimal("50.00"),
                new BigDecimal("89.99"),
                new BigDecimal("90.00"),
                new BigDecimal("100.00"));

        List<ScoreBin> bins = AnalyticsCalculator.scoreDistribution(percentages, 10);

        assertThat(bins).hasSize(10);
        assertThat(bins.stream().mapToInt(ScoreBin::count).sum()).isEqualTo(percentages.size());

        // [0,10): 0.00, 9.99
        assertThat(bins.get(0).lowerBound()).isEqualByComparingTo("0.00");
        assertThat(bins.get(0).upperBound()).isEqualByComparingTo("10.00");
        assertThat(bins.get(0).upperInclusive()).isFalse();
        assertThat(bins.get(0).count()).isEqualTo(2);

        // [10,20): 10.00
        assertThat(bins.get(1).count()).isEqualTo(1);
        // [50,60): 50.00
        assertThat(bins.get(5).count()).isEqualTo(1);
        // [80,90): 89.99
        assertThat(bins.get(8).count()).isEqualTo(1);

        // [90,100]: 90.00, 100.00 (inclusive of 100%)
        assertThat(bins.get(9).lowerBound()).isEqualByComparingTo("90.00");
        assertThat(bins.get(9).upperBound()).isEqualByComparingTo("100.00");
        assertThat(bins.get(9).upperInclusive()).isTrue();
        assertThat(bins.get(9).count()).isEqualTo(2);
    }

    @Test
    void anl02_scoreDistributionClampsOutOfRangeAndSkipsNulls() {
        List<BigDecimal> percentages = Arrays.asList(new BigDecimal("-5.00"), null, new BigDecimal("105.00"));

        List<ScoreBin> bins = AnalyticsCalculator.scoreDistribution(percentages, 5);

        assertThat(bins).hasSize(5);
        assertThat(bins.get(0).count()).isEqualTo(1);
        assertThat(bins.get(4).count()).isEqualTo(1);
        assertThat(bins.stream().mapToInt(ScoreBin::count).sum()).isEqualTo(2);
    }

    @Test
    void anl03_itemAnalysisComputesPValueAndTopBottom27Discrimination() {
        // 10 students -> top 27% = 3 students, bottom 27% = 3 students
        // Top 3 (scores 100, 90, 80) all correct; middle 4 mixed; bottom 3 (30, 20, 10) all wrong
        List<StudentItemPoint> points = List.of(
                new StudentItemPoint(new BigDecimal("100"), true, true),
                new StudentItemPoint(new BigDecimal("90"), true, true),
                new StudentItemPoint(new BigDecimal("80"), true, true),
                new StudentItemPoint(new BigDecimal("70"), true, true),
                new StudentItemPoint(new BigDecimal("60"), true, false),
                new StudentItemPoint(new BigDecimal("50"), false, false),
                new StudentItemPoint(new BigDecimal("40"), true, false),
                new StudentItemPoint(new BigDecimal("30"), true, false),
                new StudentItemPoint(new BigDecimal("20"), true, false),
                new StudentItemPoint(new BigDecimal("10"), true, false));

        ItemMetric metric = AnalyticsCalculator.itemAnalysis(points);

        assertThat(metric.attemptedCount()).isEqualTo(9);
        assertThat(metric.correctCount()).isEqualTo(4);
        assertThat(metric.pValue()).isEqualByComparingTo("0.44");
        assertThat(metric.discrimination()).isEqualByComparingTo("1.00");
    }

    @Test
    void anl03_itemAnalysisReturnsZeroDiscriminationWhenFewerThan4Students() {
        List<StudentItemPoint> threeStudents = List.of(
                new StudentItemPoint(new BigDecimal("90"), true, true),
                new StudentItemPoint(new BigDecimal("50"), true, true),
                new StudentItemPoint(new BigDecimal("10"), true, false));

        ItemMetric metric = AnalyticsCalculator.itemAnalysis(threeStudents);

        assertThat(metric.attemptedCount()).isEqualTo(3);
        assertThat(metric.correctCount()).isEqualTo(2);
        assertThat(metric.pValue()).isEqualByComparingTo("0.67");
        assertThat(metric.discrimination()).isEqualByComparingTo("0.00");
    }

    @Test
    void anl03_itemAnalysisEqualTopAndBottomProducesZeroDiscrimination() {
        List<StudentItemPoint> fourStudents = List.of(
                new StudentItemPoint(new BigDecimal("100"), true, true),
                new StudentItemPoint(new BigDecimal("75"), true, false),
                new StudentItemPoint(new BigDecimal("50"), true, false),
                new StudentItemPoint(new BigDecimal("25"), true, true));

        ItemMetric metric = AnalyticsCalculator.itemAnalysis(fourStudents);

        assertThat(metric.discrimination()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void anl05_emptyAndNullInputsReturnCleanZeros() {
        SummaryStats emptySummary = AnalyticsCalculator.summarize(List.of());
        SummaryStats nullSummary = AnalyticsCalculator.summarize(null);
        SummaryStats allNullsSummary = AnalyticsCalculator.summarize(Arrays.asList(null, null));

        for (SummaryStats stats : List.of(emptySummary, nullSummary, allNullsSummary)) {
            assertThat(stats.average()).isEqualByComparingTo("0.00");
            assertThat(stats.median()).isEqualByComparingTo("0.00");
            assertThat(stats.highest()).isEqualByComparingTo("0.00");
            assertThat(stats.lowest()).isEqualByComparingTo("0.00");
            assertThat(stats.stdDev()).isEqualByComparingTo("0.00");
        }

        List<ScoreBin> emptyBins = AnalyticsCalculator.scoreDistribution(null, 10);
        assertThat(emptyBins).hasSize(10);
        assertThat(emptyBins.stream().mapToInt(ScoreBin::count).sum()).isZero();

        ItemMetric emptyItem = AnalyticsCalculator.itemAnalysis(List.of());
        ItemMetric nullItem = AnalyticsCalculator.itemAnalysis(null);
        ItemMetric allNullItems = AnalyticsCalculator.itemAnalysis(Arrays.asList(null, null));
        ItemMetric zeroAttempted =
                AnalyticsCalculator.itemAnalysis(List.of(new StudentItemPoint(new BigDecimal("50"), false, false)));

        for (ItemMetric metric : List.of(emptyItem, nullItem, allNullItems, zeroAttempted)) {
            assertThat(metric.attemptedCount()).isZero();
            assertThat(metric.correctCount()).isZero();
            assertThat(metric.pValue()).isEqualByComparingTo("0.00");
            assertThat(metric.discrimination()).isEqualByComparingTo("0.00");
        }
    }

    @Test
    void validatesInvalidInputsAndRecordConstraints() {
        assertThatThrownBy(() -> AnalyticsCalculator.scoreDistribution(List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScoreBin(BigDecimal.ZERO, BigDecimal.TEN, false, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ItemMetric(-1, 0, BigDecimal.ZERO, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ItemMetric(0, -1, BigDecimal.ZERO, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
