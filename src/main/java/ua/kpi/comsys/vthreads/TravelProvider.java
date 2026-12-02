package ua.kpi.comsys.vthreads;

import java.util.List;

/**
 * Зовнішній провайдер даних (SkyScanner, Booking, Expedia).
 * Виклик блокуючий і може завершитися {@link RuntimeException}.
 */
public interface TravelProvider {

    String name();

    List<TravelOffer> search(SearchQuery query);
}