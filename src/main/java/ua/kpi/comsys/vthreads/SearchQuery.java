package ua.kpi.comsys.vthreads;

import java.time.LocalDate;

/**
 * Пошуковий запит клієнта.
 *
 * @param origin      IATA-код аеропорту відправлення (3 великі літери)
 * @param destination IATA-код аеропорту призначення (3 великі літери, відмінний від origin)
 * @param date        дата подорожі (від сьогодні до сьогодні + 1 рік)
 */
public record SearchQuery(
        String origin,
        String destination,
        LocalDate date
) {}