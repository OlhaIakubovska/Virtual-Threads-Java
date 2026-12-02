package ua.kpi.comsys.vthreads;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Навантажувальний бенчмарк трьох реалізацій {@link FlightHotelAggregator}.
 *
 * <p>Для кожного підходу: фаза розігріву (за замовчуванням 1 000 запитів), потім фаза
 * вимірювання (за замовчуванням 10 000 одночасних запитів). Вимірюється throughput,
 * розподіл latency (p50/p95/p99), пікова кількість платформних потоків та використання
 * купи. Усі запити в обох фазах стартують одночасно: генератор навантаження створює по
 * віртуальному потоку на клієнтський запит, тому клієнтська сторона однакова для всіх
 * трьох підходів і не обмежує їх.
 *
 * <p>Параметри (необов'язкові): {@code --requests=N}, {@code --warmup=N},
 * {@code --pool-size=N}.
 */
public final class PerformanceBenchmarkMain {

    private static final int DEFAULT_REQUESTS = 10_000;
    private static final int DEFAULT_WARMUP = 1_000;
    private static final long MB = 1024L * 1024L;
    private static final long HEAP_SAMPLE_INTERVAL_MS = 50;
    private static final List<String> AIRPORTS =
            List.of("KBP", "LHR", "JFK", "CDG", "FRA", "AMS", "WAW", "VIE", "MAD", "FCO");

    private PerformanceBenchmarkMain() {
    }

    /** Метрики одного підходу. */
    record BenchmarkResult(
            String name,
            int requests,
            double totalTimeMs,
            double throughputOpsPerSec,
            double p50Ms,
            double p95Ms,
            double p99Ms,
            int peakThreadCount,
            long heapPeakMb,
            long heapAfterMb,
            double avgOffersPerRequest,
            int failedRequests) {
    }

    public static void main(String[] args) throws IOException {
        int requests = intArg(args, "--requests", DEFAULT_REQUESTS);
        int warmup = intArg(args, "--warmup", DEFAULT_WARMUP);
        int poolSize = intArg(args, "--pool-size", ThreadPoolFlightHotelAggregator.DEFAULT_POOL_SIZE);
        if (requests < 1 || warmup < 0 || poolSize < 1) {
            throw new IllegalArgumentException(
                    "requests must be >= 1, warmup >= 0, pool-size >= 1");
        }

        List<TravelProvider> providers = SimulatedTravelProvider.defaultProviders();

        System.out.printf(Locale.ROOT,
                "Benchmark: %d warm-up + %d measured concurrent requests per approach, "
                        + "platform pool size = %d, JVM = %s%n%n",
                warmup, requests, poolSize, System.getProperty("java.version"));

        List<BenchmarkResult> results = new ArrayList<>();
        results.add(run("ThreadPool (" + poolSize + " threads)", warmup, requests,
                () -> new ThreadPoolFlightHotelAggregator(providers, poolSize)));
        results.add(run("CompletableFuture (" + poolSize + " threads)", warmup, requests,
                () -> new CompletableFutureFlightHotelAggregator(providers, poolSize)));
        results.add(run("Virtual Threads", warmup, requests,
                () -> new VirtualThreadFlightHotelAggregator(providers)));

        String report = formatReport(results, warmup, requests, poolSize);
        System.out.println(report);

        Path reportFile = Path.of("build", "reports", "benchmark-report.md");
        Files.createDirectories(reportFile.getParent());
        Files.writeString(reportFile, report);
        System.out.println("Report saved to " + reportFile.toAbsolutePath());
    }

    private static BenchmarkResult run(String name, int warmup, int requests,
                                       Supplier<CloseableAggregator> factory) {
        System.out.println("=== " + name + " ===");
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();

        try (CloseableAggregator aggregator = factory.get()) {
            if (warmup > 0) {
                System.out.println("  warm-up: " + warmup + " requests...");
                runLoad(aggregator, warmup);
            }

            System.gc();
            threads.resetPeakThreadCount();
            HeapSampler sampler = new HeapSampler();
            sampler.start();

            System.out.println("  measuring: " + requests + " requests...");
            long startNanos = System.nanoTime();
            LoadOutcome outcome = runLoad(aggregator, requests);
            long totalNanos = System.nanoTime() - startNanos;

            int peakThreads = threads.getPeakThreadCount();
            sampler.stop();
            long heapAfter = usedHeapMb();
            long heapPeak = Math.max(sampler.peakMb(), heapAfter);

            double totalMs = totalNanos / 1_000_000.0;
            double[] latenciesMs = Arrays.stream(outcome.latenciesNanos())
                    .sorted()
                    .mapToDouble(n -> n / 1_000_000.0)
                    .toArray();

            BenchmarkResult result = new BenchmarkResult(
                    name,
                    requests,
                    totalMs,
                    requests / (totalMs / 1000.0),
                    percentile(latenciesMs, 50),
                    percentile(latenciesMs, 95),
                    percentile(latenciesMs, 99),
                    peakThreads,
                    heapPeak,
                    heapAfter,
                    (double) outcome.totalOffers() / requests,
                    outcome.failed());
            System.out.printf(Locale.ROOT, "  done in %.0f ms%n%n", totalMs);
            return result;
        }
    }

    /** Результат одного прогону навантаження. */
    private record LoadOutcome(long[] latenciesNanos, long totalOffers, int failed) {
    }

    /**
     * Запускає {@code count} одночасних клієнтських запитів (віртуальний потік на запит)
     * і повертає latency кожного з них, виміряну на боці клієнта.
     */
    private static LoadOutcome runLoad(FlightHotelAggregator aggregator, int count) {
        SearchQuery[] queries = new SearchQuery[count];
        for (int i = 0; i < count; i++) {
            queries[i] = randomQuery();
        }
        long[] latencies = new long[count];
        AtomicLong offers = new AtomicLong();
        AtomicInteger failed = new AtomicInteger();

        try (ExecutorService loadGenerator = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < count; i++) {
                final int index = i;
                loadGenerator.submit(() -> {
                    long begin = System.nanoTime();
                    try {
                        AggregatedResult result = aggregator.aggregateOffers(queries[index]);
                        offers.addAndGet(result.offers().size());
                    } catch (RuntimeException e) {
                        failed.incrementAndGet();
                    } finally {
                        latencies[index] = System.nanoTime() - begin;
                    }
                });
            }
        } // close() чекає завершення всіх запитів
        return new LoadOutcome(latencies, offers.get(), failed.get());
    }

    private static SearchQuery randomQuery() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        String origin = AIRPORTS.get(random.nextInt(AIRPORTS.size()));
        String destination;
        do {
            destination = AIRPORTS.get(random.nextInt(AIRPORTS.size()));
        } while (destination.equals(origin));
        return new SearchQuery(origin, destination, LocalDate.now().plusDays(random.nextInt(1, 365)));
    }

    /** Percentile за методом nearest-rank. Масив має бути відсортований. */
    static double percentile(double[] sorted, double p) {
        if (sorted.length == 0) {
            return Double.NaN;
        }
        int rank = (int) Math.ceil(p / 100.0 * sorted.length);
        return sorted[Math.min(Math.max(rank, 1), sorted.length) - 1];
    }

    /** Формула з методички: (totalMemory - freeMemory) / (1024 * 1024). */
    private static long usedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / MB;
    }

    /** Фоновий семплер піку використання купи під час фази вимірювання. */
    private static final class HeapSampler {
        private volatile boolean running;
        private volatile long peakMb;
        private Thread thread;

        void start() {
            running = true;
            peakMb = usedHeapMb();
            thread = new Thread(() -> {
                while (running) {
                    peakMb = Math.max(peakMb, usedHeapMb());
                    try {
                        Thread.sleep(HEAP_SAMPLE_INTERVAL_MS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }, "heap-sampler");
            thread.setDaemon(true);
            thread.start();
        }

        void stop() {
            running = false;
            thread.interrupt();
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        long peakMb() {
            return peakMb;
        }
    }

    private static String formatReport(List<BenchmarkResult> results, int warmup,
                                       int requests, int poolSize) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Benchmark report\n\n");
        sb.append(String.format(Locale.ROOT,
                "Requests: %d (warm-up %d), platform pool size: %d, JVM: %s, CPUs: %d%n%n",
                requests, warmup, poolSize, System.getProperty("java.version"),
                Runtime.getRuntime().availableProcessors()));
        sb.append("| Approach | Total, ms | Throughput, ops/s | p50, ms | p95, ms | p99, ms "
                + "| Peak platform threads | Heap peak, MB | Heap after, MB | Avg offers | Failed |\n");
        sb.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        for (BenchmarkResult r : results) {
            sb.append(String.format(Locale.ROOT,
                    "| %s | %.0f | %.1f | %.1f | %.1f | %.1f | %d | %d | %d | %.2f | %d |%n",
                    r.name(), r.totalTimeMs(), r.throughputOpsPerSec(),
                    r.p50Ms(), r.p95Ms(), r.p99Ms(), r.peakThreadCount(),
                    r.heapPeakMb(), r.heapAfterMb(), r.avgOffersPerRequest(),
                    r.failedRequests()));
        }

        BenchmarkResult fastest = results.stream()
                .max((a, b) -> Double.compare(a.throughputOpsPerSec(), b.throughputOpsPerSec()))
                .orElseThrow();
        BenchmarkResult slowest = results.stream()
                .min((a, b) -> Double.compare(a.throughputOpsPerSec(), b.throughputOpsPerSec()))
                .orElseThrow();
        sb.append(String.format(Locale.ROOT,
                "%nHighest throughput: %s (%.1f ops/s), lowest: %s (%.1f ops/s), ratio x%.1f%n",
                fastest.name(), fastest.throughputOpsPerSec(),
                slowest.name(), slowest.throughputOpsPerSec(),
                fastest.throughputOpsPerSec() / slowest.throughputOpsPerSec()));
        return sb.toString();
    }

    private static int intArg(String[] args, String name, int defaultValue) {
        String prefix = name + "=";
        for (String arg : args) {
            if (arg.startsWith(prefix)) {
                try {
                    return Integer.parseInt(arg.substring(prefix.length()));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Invalid value for " + name + ": " + arg, e);
                }
            }
        }
        return defaultValue;
    }
}