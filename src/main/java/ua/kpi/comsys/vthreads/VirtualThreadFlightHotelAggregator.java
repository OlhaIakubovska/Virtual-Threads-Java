package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Реалізація 3: Virtual Threads.
 * Кожен виклик провайдера виконується у власному віртуальному потоці
 * ({@link Executors#newVirtualThreadPerTaskExecutor()}). Під час Thread.sleep
 * віртуальний потік відв'язується від потоку-носія, тож блокуючий код пишеться
 * простим синхронним стилем і масштабується до десятків тисяч одночасних запитів.
 * Пул не потрібно налаштовувати: обмеження за кількістю потоків відсутнє.
 */
public final class VirtualThreadFlightHotelAggregator implements CloseableAggregator {

    private final List<TravelProvider> providers;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public VirtualThreadFlightHotelAggregator(List<TravelProvider> providers) {
        if (providers == null || providers.isEmpty()) {
            throw new IllegalArgumentException("At least one provider is required");
        }
        this.providers = List.copyOf(providers);
    }

    @Override
    public AggregatedResult aggregateOffers(SearchQuery query) {
        long start = System.nanoTime();
        QueryValidator.validate(query);

        List<Callable<List<TravelOffer>>> tasks = new ArrayList<>(providers.size());
        for (TravelProvider provider : providers) {
            tasks.add(() -> provider.search(query));
        }

        List<TravelOffer> offers = new ArrayList<>();
        try {
            List<Future<List<TravelOffer>>> futures = executor.invokeAll(tasks);
            for (Future<List<TravelOffer>> future : futures) {
                try {
                    offers.addAll(future.get());
                } catch (ExecutionException e) {
                    // Провайдер упав ("Provider timeout") — його результат ігнорується.
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Aggregation interrupted", e);
        }
        return AggregationSupport.buildResult(query, offers, start);
    }

    /**
     * ExecutorService від newVirtualThreadPerTaskExecutor() при close() чекає завершення
     * всіх завдань (Java 19+), тож після виклику жодного «висячого» потоку не лишається.
     */
    @Override
    public void close() {
        executor.close();
    }
}