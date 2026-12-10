package colonists.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;


public class Bank {

    public static final int DEFAULT_CARDS_PER_RESOURCE = 19;

    private final EnumMap<Resource, Integer> supply = new EnumMap<>(Resource.class);

    public Bank() {
        this(DEFAULT_CARDS_PER_RESOURCE);
    }

    public Bank(int initialPerResource) {
        if (initialPerResource < 0) {
            throw new IllegalArgumentException("Начальный запас не может быть отрицательным: " + initialPerResource);
        }
        for (Resource resource : Resource.values()) {
            supply.put(resource, initialPerResource);
        }
    }

    public Map<Resource, Integer> getSupply() {
        return Collections.unmodifiableMap(new EnumMap<>(supply));
    }

    public int getCount(Resource resource) {
        Objects.requireNonNull(resource, "Ресурс не может быть null");
        return supply.getOrDefault(resource, 0);
    }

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