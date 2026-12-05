package colonists.model;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Шестиугольник (гекс) острова с ресурсом, числом жетона и 6 прилегающими узлами.
 */
public class Hex {

    private final int id;
    private final Resource resource;
    private final int numberToken;
    private final List<Integer> vertexIds;

    /**
     * Создаёт гекс острова.
     *
     * @param id          идентификатор гекса
     * @param resource    ресурс гекса или {@code null} для пустыни
     * @param numberToken число жетона (2-12, либо 0 для пустыни)
     * @param vertexIds   список ID 6 узлов по периметру гекса
     */
    public Hex(int id, Resource resource, int numberToken, List<Integer> vertexIds) {
        if (id < 0) {
            throw new IllegalArgumentException("ID гекса не может быть отрицательным: " + id);
        }
        this.id = id;
        this.resource = resource;
        this.numberToken = numberToken;
        this.vertexIds = List.copyOf(Objects.requireNonNull(vertexIds, "Список вершин не может быть null"));
    }

    public int getId() {
        return id;
    }

    public Resource getResource() {
        return resource;
    }

    public int getNumberToken() {
        return numberToken;
    }

    public boolean isDesert() {
        return resource == null;
    }

    public List<Integer> getVertexIds() {
        return Collections.unmodifiableList(vertexIds);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Hex hex)) {
            return false;
        }
        return id == hex.id;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(id);
    }

    @Override
    public String toString() {
        if (isDesert()) {
            return "Hex#" + id + "[Пустыня]";
        }
        return "Hex#" + id + "[" + resource.getTitle() + ", число " + numberToken + "]";
    }
}