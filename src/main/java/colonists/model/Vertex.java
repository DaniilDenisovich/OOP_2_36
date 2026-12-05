package colonists.model;

import java.util.Objects;

/**
 * Узел графа острова, на котором может стоять поселение или город и располагаться порт.
 */
public class Vertex {

    private final int id;
    private final PortType port;
    private Integer ownerPlayerId;
    private BuildingType building;

    /**
     * Создаёт узел графа.
     *
     * @param id   идентификатор узла
     * @param port тип порта на узле или {@code null}, если порта нет
     */
    public Vertex(int id, PortType port) {
        if (id < 0) {
            throw new IllegalArgumentException("ID узла не может быть отрицательным: " + id);
        }
        this.id = id;
        this.port = port;
    }

    public int getId() {
        return id;
    }

    public PortType getPort() {
        return port;
    }

    public Integer getOwnerPlayerId() {
        return ownerPlayerId;
    }

    public BuildingType getBuilding() {
        return building;
    }

    public boolean isOccupied() {
        return building != null;
    }

    /**
     * Размещает поселение или город на узле.
     *
     * @param playerId ID игрока-владельца
     * @param building тип постройки (SETTLEMENT или CITY)
     */
    public void placeBuilding(int playerId, BuildingType building) {
        Objects.requireNonNull(building, "Тип постройки не может быть null");
        if (building == BuildingType.ROAD) {
            throw new IllegalArgumentException("Дорога строится на ребре, а не на узле");
        }
        this.ownerPlayerId = playerId;
        this.building = building;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Vertex vertex)) {
            return false;
        }
        return id == vertex.id;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(id);
    }

    @Override
    public String toString() {
        String base = "Vertex#" + id;
        if (building != null) {
            base += " (" + building.getTitle() + ", игрок #" + ownerPlayerId + ")";
        }
        if (port != null) {
            base += " [" + port.getTitle() + "]";
        }
        return base;
    }
}