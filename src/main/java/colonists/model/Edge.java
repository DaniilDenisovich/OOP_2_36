package colonists.model;


public class Edge {

    private final int id;
    private final int vertexA;
    private final int vertexB;
    private Integer ownerPlayerId;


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

    public int getOtherVertex(int vertexId) {
        if (vertexId == vertexA) {
            return vertexB;
        }
        if (vertexId == vertexB) {
            return vertexA;
        }
        throw new IllegalArgumentException("Узел " + vertexId + " не принадлежит ребру #" + id);
    }


    public boolean connects(int vertexId) {
        return vertexId == vertexA || vertexId == vertexB;
    }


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