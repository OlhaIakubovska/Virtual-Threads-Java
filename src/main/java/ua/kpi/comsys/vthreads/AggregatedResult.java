package ua.kpi.comsys.vthreads;

import java.util.List;

/**
 * Підсумковий результат агрегації.
 *
 * @param traceId         ідентифікатор транзакції ("TRACE-FLIGHT-" + UUID)
 * @param query           оригінальний запит
 * @param offers          об'єднаний список пропозицій від успішних провайдерів
 * @param executionTimeMs час виконання в мілісекундах
 */
public record AggregatedResult(
        String traceId,
        SearchQuery query,
        List<TravelOffer> offers,
        long executionTimeMs
) {}