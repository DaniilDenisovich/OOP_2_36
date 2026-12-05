package colonists.model;

/**
 * Ребро графа между двумя узлами, на котором может быть построена дорога.
 */
public class Edge {

    private final int id;
    private final int vertexA;
    private final int vertexB;
    private Integer ownerPlayerId;

    /**
     * Создаёт ребро между двумя узлами.
     *
     * @param id      идентификатор ребра
     * @param vertexA ID первого узла
     * @param vertexB ID второго узла
     */
    public Edge(int id, int vertexA, int vertexB) {
        if (id < 0) {
            throw new IllegalArgumentException("ID ребра не может быть отрицательным: " + id);
        }
        if (vertexA == vertexB) {
            throw new IllegalArgumentException("Ребро не может соединять узел сам с собой: " + vertexA);
        }
        this.id = id;
        this.vertexA = vertexA;
        this.vertexB = vertexB;
    }

    public int getId() {
        return id;
    }

    public int getVertexA() {
        return vertexA;
    }

    public int getVertexB() {
        return vertexB;
    }

    public Integer getOwnerPlayerId() {
        return ownerPlayerId;
    }

    public boolean isOccupied() {
        return ownerPlayerId != null;
    }

    /**
     * Возвращает противоположный конец ребра по одному из узлов.
     *
     * @param vertexId ID одного из концов ребра
     * @return ID второго конца ребра
     */
    public int getOtherVertex(int vertexId) {
        if (vertexId == vertexA) {
            return vertexB;
        }
        if (vertexId == vertexB) {
            return vertexA;
        }
        throw new IllegalArgumentException("Узел " + vertexId + " не принадлежит ребру #" + id);
    }

    /**
     * Проверяет, касается ли ребро указанного узла.
     *
     * @param vertexId ID узла
     * @return {@code true}, если узел является концом ребра
     */
    public boolean connects(int vertexId) {
        return vertexId == vertexA || vertexId == vertexB;
    }

    /**
     * Строит дорогу игрока на ребре.
     *
     * @param playerId ID игрока
     */
    public void buildRoad(int playerId) {
        this.ownerPlayerId = playerId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Edge edge)) {
            return false;
        }
        return id == edge.id;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(id);
    }

    @Override
    public String toString() {
        String roadInfo = isOccupied() ? " [Дорога игрока #" + ownerPlayerId + "]" : " [Свободно]";
        return "Edge#" + id + "(" + vertexA + "--" + vertexB + ")" + roadInfo;
    }
}