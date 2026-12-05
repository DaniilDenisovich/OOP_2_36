package colonists.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Банк ресурсов: хранит общий запас карт ресурсов и управляет их выдачей и приёмом.
 */
public class Bank {

    public static final int DEFAULT_CARDS_PER_RESOURCE = 19;

    private final EnumMap<Resource, Integer> supply = new EnumMap<>(Resource.class);

    /**
     * Создаёт банк со стандартным запасом карт на каждый ресурс (19 карт).
     */
    public Bank() {
        this(DEFAULT_CARDS_PER_RESOURCE);
    }

    /**
     * Создаёт банк с заданным начальным количеством карт каждого ресурса.
     *
     * @param initialPerResource число карт каждого ресурса (>= 0)
     */
    public Bank(int initialPerResource) {
        if (initialPerResource < 0) {
            throw new IllegalArgumentException("Начальный запас не может быть отрицательным: " + initialPerResource);
        }
        for (Resource resource : Resource.values()) {
            supply.put(resource, initialPerResource);
        }
    }

    /**
     * Возвращает неизменяемую копию текущего запаса ресурсов в банке.
     *
     * @return карта «ресурс -> остаток в банке»
     */
    public Map<Resource, Integer> getSupply() {
        return Collections.unmodifiableMap(new EnumMap<>(supply));
    }

    /**
     * Возвращает остаток карт конкретного ресурса в банке.
     *
     * @param resource вид ресурса
     * @return количество карт в банке
     */
    public int getCount(Resource resource) {
        Objects.requireNonNull(resource, "Ресурс не может быть null");
        return supply.getOrDefault(resource, 0);
    }

    /**
     * Выдаёт запрошенное количество карт ресурса (либо меньше, если в банке не хватает).
     *
     * @param resource вид ресурса
     * @param requested желаемое количество карт (>= 0)
     * @return фактически выданное количество карт
     */
    public int draw(Resource resource, int requested) {
        Objects.requireNonNull(resource, "Ресурс не может быть null");
        if (requested < 0) {
            throw new IllegalArgumentException("Запрашиваемое количество не может быть отрицательным: " + requested);
        }
        int available = supply.get(resource);
        int granted = Math.min(available, requested);
        supply.put(resource, available - granted);
        return granted;
    }

    /**
     * Возвращает карты ресурса обратно в банк (например, при постройке, обмене или сбросе при 7).
     *
     * @param resource вид ресурса
     * @param amount   количество возвращаемых карт (>= 0)
     */
    public void deposit(Resource resource, int amount) {
        Objects.requireNonNull(resource, "Ресурс не может быть null");
        if (amount < 0) {
            throw new IllegalArgumentException("Возвращаемое количество не может быть отрицательным: " + amount);
        }
        supply.put(resource, supply.get(resource) + amount);
    }

    @Override
    public String toString() {
        return "Банк" + supply;
    }
}