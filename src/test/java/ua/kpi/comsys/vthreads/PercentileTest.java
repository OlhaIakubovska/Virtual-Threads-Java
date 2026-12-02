package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;

import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PercentileTest {

    @Test
    void nearestRankOnOneToHundred() {
        double[] sorted = IntStream.rangeClosed(1, 100).asDoubleStream().toArray();
        assertEquals(50.0, PerformanceBenchmarkMain.percentile(sorted, 50));
        assertEquals(95.0, PerformanceBenchmarkMain.percentile(sorted, 95));
        assertEquals(99.0, PerformanceBenchmarkMain.percentile(sorted, 99));
    }

    @Test
    void singleElementAndEmptyInput() {
        assertEquals(7.0, PerformanceBenchmarkMain.percentile(new double[] {7.0}, 99));
        assertTrue(Double.isNaN(PerformanceBenchmarkMain.percentile(new double[0], 50)));
    }
}