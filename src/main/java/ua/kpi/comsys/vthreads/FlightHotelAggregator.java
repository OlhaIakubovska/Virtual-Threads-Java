package ua.kpi.comsys.vthreads;

/**
 * Сервіс агрегації тарифів авіаперельотів та готелів.
 */
public interface FlightHotelAggregator {

    /**
     * Валідує запит, паралельно опитує провайдерів і об'єднує результати успішних.
     *
     * @throws IllegalArgumentException якщо запит не проходить валідацію
     */
    AggregatedResult aggregateOffers(SearchQuery query);
}