package colonists.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Граф игрового поля («Колонизаторы»): хранит гексы, узлы, рёбра,
 * списки смежности, позицию разбойника и проверки геометрии размещения.
 */
public class Board {

    private final Map<Integer, Hex> hexes = new LinkedHashMap<>();
    private final Map<Integer, Vertex> vertices = new LinkedHashMap<>();
    private final Map<Integer, Edge> edges = new LinkedHashMap<>();

    // Списки смежности на коллекциях: узел -> соседние узлы и узел -> инцидентные рёбра
    private final Map<Integer, Set<Integer>> adjacentVertices = new LinkedHashMap<>();
    private final Map<Integer, List<Integer>> incidentEdges = new LinkedHashMap<>();

    private int robberHexId;

    /**
     * Создаёт поле с заданными элементами графа и начальной позицией разбойника.
     *
     * @param hexList     список гексов
     * @param vertexList  список узлов
     * @param edgeList    список рёбер
     * @param robberHexId ID гекса, на котором стоит разбойник
     */
    public Board(List<Hex> hexList, List<Vertex> vertexList, List<Edge> edgeList, int robberHexId) {
        Objects.requireNonNull(hexList, "Список гексов не может быть null");
        Objects.requireNonNull(vertexList, "Список узлов не может быть null");
        Objects.requireNonNull(edgeList, "Список рёбер не может быть null");

        for (Hex hex : hexList) {
            hexes.put(hex.getId(), hex);
        }
        for (Vertex vertex : vertexList) {
            vertices.put(vertex.getId(), vertex);
            adjacentVertices.put(vertex.getId(), new LinkedHashSet<>());
            incidentEdges.put(vertex.getId(), new ArrayList<>());
        }
        for (Edge edge : edgeList) {
            edges.put(edge.getId(), edge);
            adjacentVertices.get(edge.getVertexA()).add(edge.getVertexB());
            adjacentVertices.get(edge.getVertexB()).add(edge.getVertexA());
            incidentEdges.get(edge.getVertexA()).add(edge.getId());
            incidentEdges.get(edge.getVertexB()).add(edge.getId());
        }

        if (!hexes.containsKey(robberHexId)) {
            throw new IllegalArgumentException("Некорректный ID гекса для разбойника: " + robberHexId);
        }
        this.robberHexId = robberHexId;
    }

    public Map<Integer, Hex> getHexes() {
        return Collections.unmodifiableMap(hexes);
    }

    public Map<Integer, Vertex> getVertices() {
        return Collections.unmodifiableMap(vertices);
    }

    public Map<Integer, Edge> getEdges() {
        return Collections.unmodifiableMap(edges);
    }

    public Hex getHex(int hexId) {
        Hex hex = hexes.get(hexId);
        if (hex == null) {
            throw new IllegalArgumentException("Гекс не найден: " + hexId);
        }
        return hex;
    }

    public Vertex getVertex(int vertexId) {
        Vertex vertex = vertices.get(vertexId);
        if (vertex == null) {
            throw new IllegalArgumentException("Узел не найден: " + vertexId);
        }
        return vertex;
    }

    public Edge getEdge(int edgeId) {
        Edge edge = edges.get(edgeId);
        if (edge == null) {
            throw new IllegalArgumentException("Ребро не найдено: " + edgeId);
        }
        return edge;
    }

    /**
     * Возвращает ID узлов, напрямую соединённых ребром с заданным узлом.
     *
     * @param vertexId ID узла
     * @return множество соседних узлов
     */
    public Set<Integer> getAdjacentVertexIds(int vertexId) {
        Set<Integer> neighbors = adjacentVertices.get(vertexId);
        if (neighbors == null) {
            throw new IllegalArgumentException("Узел не найден: " + vertexId);
        }
        return Collections.unmodifiableSet(neighbors);
    }

    /**
     * Возвращает ID рёбер, выходящих из заданного узла.
     *
     * @param vertexId ID узла
     * @return список ID инцидентных рёбер
     */
    public List<Integer> getIncidentEdgeIds(int vertexId) {
        List<Integer> list = incidentEdges.get(vertexId);
        if (list == null) {
            throw new IllegalArgumentException("Узел не найден: " + vertexId);
        }
        return Collections.unmodifiableList(list);
    }

    public int getRobberHexId() {
        return robberHexId;
    }

    public void setRobberHexId(int robberHexId) {
        if (!hexes.containsKey(robberHexId)) {
            throw new IllegalArgumentException("Гекс не найден: " + robberHexId);
        }
        this.robberHexId = robberHexId;
    }

    /**
     * Проверяет правило дистанции: все соседние узлы должны быть свободны.
     *
     * @param vertexId ID проверяемого узла
     * @return {@code true}, если ни один соседний узел не занят постройкой
     */
    public boolean isDistanceRuleSatisfied(int vertexId) {
        for (int neighborId : getAdjacentVertexIds(vertexId)) {
            if (getVertex(neighborId).isOccupied()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Проверяет, примыкает ли к узлу хотя бы одна дорога указанного игрока.
     *
     * @param playerId ID игрока
     * @param vertexId ID узла
     * @return {@code true}, если у узла есть дорога игрока
     */
    public boolean hasOwnedRoadAtVertex(int playerId, int vertexId) {
        for (int edgeId : getIncidentEdgeIds(vertexId)) {
            if (Integer.valueOf(playerId).equals(getEdge(edgeId).getOwnerPlayerId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Проверяет, можно ли присоединить новую дорогу игрока на ребре {@code edgeId}
     * к его существующей постройке или дороге (без прохода через чужое поселение/город).
     *
     * @param playerId ID игрока
     * @param edgeId   ID целевого ребра
     * @return {@code true}, если ребро связывается с сетью игрока
     */
    public boolean canConnectRoad(int playerId, int edgeId) {
        Edge targetEdge = getEdge(edgeId);
        int[] endpoints = {targetEdge.getVertexA(), targetEdge.getVertexB()};

        for (int vertexId : endpoints) {
            Vertex vertex = getVertex(vertexId);
            if (vertex.isOccupied()) {
                if (Integer.valueOf(playerId).equals(vertex.getOwnerPlayerId())) {
                    return true;
                }
                continue;
            }
            for (int incidentEdgeId : getIncidentEdgeIds(vertexId)) {
                if (incidentEdgeId != edgeId
                        && Integer.valueOf(playerId).equals(getEdge(incidentEdgeId).getOwnerPlayerId())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Проверяет, есть ли у игрока постройка на одном из узлов указанного гекса.
     *
     * @param hexId    ID гекса
     * @param playerId ID игрока
     * @return {@code true}, если игрок владеет хотя бы одним узлом гекса
     */
    public boolean hasBuildingOnHex(int hexId, int playerId) {
        for (int vertexId : getHex(hexId).getVertexIds()) {
            Vertex vertex = getVertex(vertexId);
            if (vertex.isOccupied() && Integer.valueOf(playerId).equals(vertex.getOwnerPlayerId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Находит самый выгодный порт игрока, поддерживающий обмен указанного ресурса.
     *
     * @param playerId     ID игрока
     * @param giveResource отдаваемый ресурс
     * @return наиболее выгодный порт или {@code null}, если подходящего порта нет
     */
    public PortType findBestPort(int playerId, Resource giveResource) {
        Objects.requireNonNull(giveResource, "Отдаваемый ресурс не может быть null");

        PortType bestPort = null;
        for (Vertex vertex : vertices.values()) {
            PortType port = vertex.getPort();
            if (port != null
                    && vertex.isOccupied()
                    && Integer.valueOf(playerId).equals(vertex.getOwnerPlayerId())
                    && port.supports(giveResource)) {
                if (bestPort == null || port.getRate() < bestPort.getRate()) {
                    bestPort = port;
                }
            }
        }
        return bestPort;
    }

    /**
     * Возвращает лучший курс обмена ресурса для игрока с учётом его портов и базового курса банка.
     *
     * @param playerId        ID игрока
     * @param giveResource    отдаваемый ресурс
     * @param defaultBankRate базовый курс банка (например, 4)
     * @return минимальный доступный курс обмена
     */
    public int getBestTradeRate(int playerId, Resource giveResource, int defaultBankRate) {
        PortType bestPort = findBestPort(playerId, giveResource);
        return (bestPort != null && bestPort.getRate() < defaultBankRate)
                ? bestPort.getRate()
                : defaultBankRate;
    }
}