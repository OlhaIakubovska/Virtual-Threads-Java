package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Реалізація 2: асинхронна модель на {@link CompletableFuture}.
 * Кожен виклик провайдера — {@code supplyAsync}, збій перетворюється на порожній
 * список через {@code exceptionally}, результати комбінуються через {@code allOf}.
 * Підзадачі виконуються на окремому фіксованому пулі платформних потоків
 * (того ж розміру, що й у ThreadPool-реалізації, для чесного порівняння),
 * тому блокуючий sleep усередині supplyAsync так само займає потік ОС.
 */
public final class CompletableFutureFlightHotelAggregator implements CloseableAggregator {

    public static final int DEFAULT_POOL_SIZE = 10;

    private final List<TravelProvider> providers;
    private final ExecutorService executor;

    public CompletableFutureFlightHotelAggregator(List<TravelProvider> providers) {
        this(providers, DEFAULT_POOL_SIZE);
    }

    public CompletableFutureFlightHotelAggregator(List<TravelProvider> providers, int poolSize) {
        if (providers == null || providers.isEmpty()) {
            throw new IllegalArgumentException("At least one provider is required");
        }
        if (poolSize < 1) {
            throw new IllegalArgumentException("Pool size must be >= 1, got " + poolSize);
        }
        this.providers = List.copyOf(providers);
        AtomicInteger counter = new AtomicInteger();
        this.executor = Executors.newFixedThreadPool(poolSize, runnable -> {
            Thread thread = new Thread(runnable, "cf-provider-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public AggregatedResult aggregateOffers(SearchQuery query) {
        long start = System.nanoTime();
        QueryValidator.validate(query);

        List<CompletableFuture<List<TravelOffer>>> futures = new ArrayList<>(providers.size());
        for (TravelProvider provider : providers) {
            futures.add(CompletableFuture
                    .supplyAsync(() -> provider.search(query), executor)
                    // Збій провайдера ігнорується: його внесок — порожній список.
                    .exceptionally(error -> List.of()));
        }

        List<TravelOffer> offers;
        try {
            offers = CompletableFuture
                    .allOf(futures.toArray(new CompletableFuture<?>[0]))
                    .thenApply(ignored -> {
                        List<TravelOffer> merged = new ArrayList<>();
                        for (CompletableFuture<List<TravelOffer>> future : futures) {
                            merged.addAll(future.join());
                        }
                        return merged;
                    })
                    .join();
        } catch (CompletionException e) {
            throw new IllegalStateException("Aggregation failed", e.getCause());
        }
        return AggregationSupport.buildResult(query, offers, start);
    }

    @Override
    public void close() {
        AggregationSupport.shutdown(executor);
    }
}