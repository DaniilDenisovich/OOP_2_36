package colonists.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Фабрика для детерминированного создания поля острова («Колонизаторы»)
 * по генератору случайных чисел с заданным зерном.
 */
public class BoardFactory {

    private record GridPoint(int x, int y) {
    }

    // Смещения 6 углов шестиугольника на целочисленной сетке
    private static final int[][] CORNER_OFFSETS = {
            {0, -2},
            {1, -1},
            {1, 1},
            {0, 2},
            {-1, 1},
            {-1, -1}
    };

    // Стандартные 9 портов классического поля
    private static final List<PortType> STANDARD_PORTS = List.of(
            PortType.GENERIC_3_TO_1,
            PortType.WOOD_2_TO_1,
            PortType.BRICK_2_TO_1,
            PortType.GENERIC_3_TO_1,
            PortType.SHEEP_2_TO_1,
            PortType.WHEAT_2_TO_1,
            PortType.GENERIC_3_TO_1,
            PortType.ORE_2_TO_1,
            PortType.GENERIC_3_TO_1
    );

    /**
     * Создаёт поле из 19 гексов, 54 узлов и 72 рёбер с использованием переданного {@link Random}.
     *
     * @param random генератор случайных чисел с фиксированным зерном
     * @return готовое игровое поле
     */
    public Board createStandardBoard(Random random) {
        if (random == null) {
            throw new IllegalArgumentException("Генератор случайных чисел не может быть null");
        }

        List<int[]> axialCoords = generate19HexAxialCoords();
        List<Resource> resources = createShuffledResources(random);
        List<Integer> tokens = createShuffledNumberTokens(random);

        Map<GridPoint, Integer> pointToVertexId = new LinkedHashMap<>();
        List<Vertex> vertices = new ArrayList<>();
        List<Hex> hexes = new ArrayList<>();
        int desertHexId = 0;

        int tokenIndex = 0;
        for (int hexId = 0; hexId < axialCoords.size(); hexId++) {
            int q = axialCoords.get(hexId)[0];
            int r = axialCoords.get(hexId)[1];
            Resource resource = resources.get(hexId);

            int token = 0;
            if (resource == null) {
                desertHexId = hexId;
            } else {
                token = tokens.get(tokenIndex++);
            }

            int cx = 2 * q + r;
            int cy = 3 * r;

            List<Integer> hexVertexIds = new ArrayList<>(6);
            for (int[] offset : CORNER_OFFSETS) {
                GridPoint corner = new GridPoint(cx + offset[0], cy + offset[1]);
                Integer vertexId = pointToVertexId.get(corner);
                if (vertexId == null) {
                    vertexId = vertices.size();
                    pointToVertexId.put(corner, vertexId);
                    vertices.add(new Vertex(vertexId, null));
                }
                hexVertexIds.add(vertexId);
            }

            hexes.add(new Hex(hexId, resource, token, hexVertexIds));
        }

        List<Edge> edges = buildEdgesFromHexes(hexes);
        assignPortsToBoundaryVertices(vertices, edges, random);

        return new Board(hexes, vertices, edges, desertHexId);
    }

    private List<int[]> generate19HexAxialCoords() {
        List<int[]> coords = new ArrayList<>(19);
        for (int q = -2; q <= 2; q++) {
            int r1 = Math.max(-2, -q - 2);
            int r2 = Math.min(2, -q + 2);
            for (int r = r1; r <= r2; r++) {
                coords.add(new int[]{q, r});
            }
        }
        return coords;
    }

    private List<Resource> createShuffledResources(Random random) {
        List<Resource> pool = new ArrayList<>(19);
        for (int i = 0; i < 4; i++) {
            pool.add(Resource.WOOD);
            pool.add(Resource.BRICK);
            pool.add(Resource.SHEEP);
            pool.add(Resource.WHEAT);
        }
        for (int i = 0; i < 3; i++) {
            pool.add(Resource.ORE);
        }
        pool.add(null); // Пустыня
        Collections.shuffle(pool, random);
        return pool;
    }

    private List<Integer> createShuffledNumberTokens(Random random) {
        List<Integer> tokens = new ArrayList<>(List.of(
                2, 3, 3, 4, 4, 5, 5, 6, 6, 8, 8, 9, 9, 10, 10, 11, 11, 12
        ));
        Collections.shuffle(tokens, random);
        return tokens;
    }

    private List<Edge> buildEdgesFromHexes(List<Hex> hexes) {
        Map<Long, Edge> uniqueEdges = new LinkedHashMap<>();
        List<Edge> result = new ArrayList<>();

        for (Hex hex : hexes) {
            List<Integer> vIds = hex.getVertexIds();
            for (int i = 0; i < 6; i++) {
                int a = vIds.get(i);
                int b = vIds.get((i + 1) % 6);
                int min = Math.min(a, b);
                int max = Math.max(a, b);
                long key = (((long) min) << 32) | (max & 0xffffffffL);

                if (!uniqueEdges.containsKey(key)) {
                    Edge edge = new Edge(result.size(), min, max);
                    uniqueEdges.put(key, edge);
                    result.add(edge);
                }
            }
        }
        return result;
    }

    private void assignPortsToBoundaryVertices(List<Vertex> vertices, List<Edge> edges, Random random) {
        // Подсчитываем, сколько гексов примыкает к каждому узлу: краевые узлы имеют степень < 3
        int[] hexDegree = new int[vertices.size()];
        // Чтобы быстро найти краевые пары узлов, соберём граничные узлы в порядке обхода периметра
        List<Integer> boundaryVertices = new ArrayList<>();
        for (int i = 0; i < vertices.size(); i++) {
            // У всех 54 узлов в стандартном острове 19 гексов степень в графе рёбер 2 или 3;
            // выберем узлы с наименьшими/крайними ID среди тех, у кого ровно 2 инцидентных ребра
            int incidentCount = 0;
            for (Edge e : edges) {
                if (e.connects(i)) {
                    incidentCount++;
                }
            }
            if (incidentCount == 2) {
                boundaryVertices.add(i);
            }
        }

        List<PortType> shuffledPorts = new ArrayList<>(STANDARD_PORTS);
        Collections.shuffle(shuffledPorts, random);

        // Назначаем порты парам узлов вдоль границы
        int portIdx = 0;
        for (int i = 0; i + 1 < boundaryVertices.size() && portIdx < shuffledPorts.size(); i += 2) {
            int v1 = boundaryVertices.get(i);
            int v2 = boundaryVertices.get(i + 1);
            PortType port = shuffledPorts.get(portIdx++);
            vertices.set(v1, new Vertex(v1, port));
            vertices.set(v2, new Vertex(v2, port));
        }
    }
}