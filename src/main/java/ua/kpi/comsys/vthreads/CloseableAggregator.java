package ua.kpi.comsys.vthreads;

/**
 * Агрегатор, що володіє ресурсами (пул потоків / executor) і має бути закритий
 * після використання. Використовується з try-with-resources, щоб не було витоків.
 */
public interface CloseableAggregator extends FlightHotelAggregator, AutoCloseable {

    /** Коректно зупиняє внутрішні потоки; не кидає перевірених винятків. */
    @Override
    void close();
}