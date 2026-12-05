package colonists.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Игрок партии: хранит идентификатор, имя и текущую руку ресурсов.
 */
public class Player {

    private final int id;
    private final String name;
    private final EnumMap<Resource, Integer> hand = new EnumMap<>(Resource.class);

    /**
     * Создаёт игрока с пустой рукой ресурсов.
     *
     * @param id   уникальный идентификатор игрока (например, 1, 2, 3...)
     * @param name имя или обозначение игрока
     */
    public Player(int id, String name) {
        if (id <= 0) {
            throw new IllegalArgumentException("ID игрока должен быть положительным: " + id);
        }
        this.id = id;
        this.name = Objects.requireNonNull(name, "Имя игрока не может быть null");
        for (Resource resource : Resource.values()) {
            hand.put(resource, 0);
        }
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    /**
     * Возвращает неизменяемую копию текущей руки ресурсов игрока.
     *
     * @return карта «ресурс -> количество карт»
     */
    public Map<Resource, Integer> getHand() {
        return Collections.unmodifiableMap(new EnumMap<>(hand));
    }

    /**
     * Возвращает число карт конкретного ресурса в руке.
     *
     * @param resource вид ресурса
     * @return количество карт
     */
    public int getResourceCount(Resource resource) {
        Objects.requireNonNull(resource, "Ресурс не может быть null");
        return hand.getOrDefault(resource, 0);
    }

    /**
     * Возвращает общее количество карт ресурсов на руках игрока.
     *
     * @return суммарное число карт
     */
    public int getTotalCards() {
        int total = 0;
        for (int count : hand.values()) {
            total += count;
        }
        return total;
    }

    /**
     * Проверяет, достаточно ли у игрока ресурсов согласно указанной карте затрат.
     *
     * @param cost требуемые ресурсы («ресурс -> количество»)
     * @return {@code true}, если ресурсов хватает по всем позициям
     */
    public boolean canAfford(Map<Resource, Integer> cost) {
        Objects.requireNonNull(cost, "Карта затрат не может быть null");
        for (Map.Entry<Resource, Integer> entry : cost.entrySet()) {
            Resource res = entry.getKey();
            int needed = entry.getValue();
            if (needed < 0) {
                throw new IllegalArgumentException("Количество ресурса не может быть отрицательным: " + needed);
            }
            if (getResourceCount(res) < needed) {
                return false;
            }
        }
        return true;
    }

    /**
     * Добавляет карты указанного ресурса в руку игрока.
     *
     * @param resource вид ресурса
     * @param amount   количество карт (>= 0)
     */
    public void addResource(Resource resource, int amount) {
        Objects.requireNonNull(resource, "Ресурс не может быть null");
        if (amount < 0) {
            throw new IllegalArgumentException("Добавляемое количество не может быть отрицательным: " + amount);
        }
        hand.put(resource, hand.get(resource) + amount);
    }

    /**
     * Списывает карты указанного ресурса из руки игрока.
     *
     * @param resource вид ресурса
     * @param amount   количество карт (>= 0)
     * @throws IllegalStateException если карт не хватает
     */
    public void removeResource(Resource resource, int amount) {
        Objects.requireNonNull(resource, "Ресурс не может быть null");
        if (amount < 0) {
            throw new IllegalArgumentException("Списываемое количество не может быть отрицательным: " + amount);
        }
        int current = hand.get(resource);
        if (current < amount) {
            throw new IllegalStateException("Недостаточно ресурса " + resource.getTitle()
                    + " у игрока " + name + ": есть " + current + ", нужно " + amount);
        }
        hand.put(resource, current - amount);
    }

    /**
     * Списывает набор ресурсов (например, стоимость постройки или плату за обмен).
     *
     * @param cost карта списываемых ресурсов
     */
    public void payCost(Map<Resource, Integer> cost) {
        if (!canAfford(cost)) {
            throw new IllegalStateException("Игрок " + name + " не может оплатить требуемые ресурсы");
        }
        for (Map.Entry<Resource, Integer> entry : cost.entrySet()) {
            removeResource(entry.getKey(), entry.getValue());
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Player player)) {
            return false;
        }
        return id == player.id;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(id);
    }

    @Override
    public String toString() {
        return "Игрок #" + id + " (" + name + "), карт в руке: " + getTotalCards();
    }
}