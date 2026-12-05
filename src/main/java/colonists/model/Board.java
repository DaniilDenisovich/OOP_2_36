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
 * списки смежности и текущее положение разбойника.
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
}