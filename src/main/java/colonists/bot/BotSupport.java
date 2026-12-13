package colonists.bot;

import colonists.engine.GameEngine;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Board;
import colonists.model.BuildingType;
import colonists.model.Edge;
import colonists.model.Hex;
import colonists.model.Player;
import colonists.model.Resource;
import colonists.model.Vertex;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Вспомогательные алгоритмы оценки узлов, рёбер, вероятностей бросков и действий с разбойником
 * для стратегий ботов.
 */
final class BotSupport {

    private BotSupport() {
    }

    /**
     * Возвращает количество комбинаций на 2d6 (от 1 до 5), дающих указанное число гекса.
     */
    static int getTokenWeight(int numberToken) {
        return switch (numberToken) {
            case 6, 8 -> 5;
            case 5, 9 -> 4;
            case 4, 10 -> 3;
            case 3, 11 -> 2;
            case 2, 12 -> 1;
            default -> 0;
        };
    }

    /**
     * Вычисляет суммарный вероятностный вес всех не-пустынных гексов, прилегающих к узлу.
     */
    static int evaluateVertexProduction(Board board, int vertexId) {
        int score = 0;
        for (Hex hex : board.getHexes().values()) {
            if (!hex.isDesert() && hex.getVertexIds().contains(vertexId)) {
                score += getTokenWeight(hex.getNumberToken());
            }
        }
        return score;
    }

    /**
     * Возвращает количество не-пустынных гексов, прилегающих к узлу.
     */
    static int countResourceHexes(Board board, int vertexId) {
        int count = 0;
        for (Hex hex : board.getHexes().values()) {
            if (!hex.isDesert() && hex.getVertexIds().contains(vertexId)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Проверяет, есть ли у узла хотя бы одно свободное примыкающее ребро.
     */
    static boolean hasFreeIncidentEdge(Board board, int vertexId) {
        for (int edgeId : board.getIncidentEdgeIds(vertexId)) {
            if (!board.getEdge(edgeId).isOccupied()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Возвращает ID первого свободного ребра, примыкающего к узлу.
     */
    static int findFirstFreeIncidentEdge(Board board, int vertexId) {
        for (int edgeId : board.getIncidentEdgeIds(vertexId)) {
            if (!board.getEdge(edgeId).isOccupied()) {
                return edgeId;
            }
        }
        throw new IllegalStateException("Нет свободного ребра у узла #" + vertexId);
    }

    /**
     * Проверяет, есть ли у игрока хотя бы одно поселение, доступное для улучшения до города.
     */
    static boolean hasOwnedSettlement(Board board, int playerId) {
        for (Vertex v : board.getVertices().values()) {
            if (Integer.valueOf(playerId).equals(v.getOwnerPlayerId())
                    && v.getBuilding() == BuildingType.SETTLEMENT) {
                return true;
            }
        }
        return false;
    }

    /**
     * Возвращает список всех поселений игрока на поле.
     */
    static List<Vertex> getOwnedSettlements(Board board, int playerId) {
        List<Vertex> result = new ArrayList<>();
        for (Vertex v : board.getVertices().values()) {
            if (Integer.valueOf(playerId).equals(v.getOwnerPlayerId())
                    && v.getBuilding() == BuildingType.SETTLEMENT) {
                result.add(v);
            }
        }
        return result;
    }

    /**
     * Возвращает список всех свободных узлов, на которых игрок может построить поселение прямо сейчас.
     */
    static List<Vertex> getAvailableSettlementVertices(Board board, int playerId) {
        List<Vertex> result = new ArrayList<>();
        for (Vertex v : board.getVertices().values()) {
            if (!v.isOccupied()
                    && board.isDistanceRuleSatisfied(v.getId())
                    && board.hasOwnedRoadAtVertex(playerId, v.getId())) {
                result.add(v);
            }
        }
        return result;
    }

    /**
     * Возвращает список всех свободных рёбер, к которым игрок может присоединить новую дорогу.
     */
    static List<Edge> getAvailableRoadEdges(Board board, int playerId) {
        List<Edge> result = new ArrayList<>();
        for (Edge e : board.getEdges().values()) {
            if (!e.isOccupied() && board.canConnectRoad(playerId, e.getId())) {
                result.add(e);
            }
        }
        return result;
    }

    /**
     * Выбирает сброс половины карт при выпадении 7, стараясь сохранить ресурсы,
     * имеющие наибольший приоритет для текущей стратегии.
     */
    static Move chooseSmartDiscard(Player player, Comparator<Resource> keepPriorityComparator) {
        int remaining = player.getTotalCards() / 2;
        Map<Resource, Integer> discard = new EnumMap<>(Resource.class);

        List<Resource> discardOrder = new ArrayList<>(List.of(Resource.values()));
        discardOrder.sort(keepPriorityComparator);

        for (Resource res : discardOrder) {
            int take = Math.min(player.getResourceCount(res), remaining);
            if (take > 0) {
                discard.put(res, take);
                remaining -= take;
            }
            if (remaining == 0) {
                break;
            }
        }
        return new Move.DiscardCards(player.getId(), discard);
    }

    /**
     * Выбирает оптимальный гекс для перемещения разбойника (блокируя соперников и не мешая себе)
     * и определяет наиболее опасную жертву для кражи карты.
     */
    static Move chooseSmartRobber(GameState state, int playerId) {
        Board board = state.getBoard();
        int currentHexId = board.getRobberHexId();

        Hex bestHex = board.getHexes().values().stream()
                .filter(h -> h.getId() != currentHexId)
                .max(Comparator.comparingInt((Hex h) -> scoreHexForRobber(state, board, h, playerId))
                        .thenComparingInt(Hex::getId))
                .orElseThrow();

        Integer victimId = findBestVictimOnHex(state, board, bestHex.getId(), playerId);
        return new Move.MoveRobber(playerId, bestHex.getId(), victimId);
    }

    private static int scoreHexForRobber(GameState state, Board board, Hex hex, int actorId) {
        if (hex.isDesert()) {
            return -10;
        }
        int opponentPressure = 0;
        int selfPenalty = 0;

        for (int vertexId : hex.getVertexIds()) {
            Vertex v = board.getVertex(vertexId);
            if (!v.isOccupied() || v.getOwnerPlayerId() == null) {
                continue;
            }
            int weight = (v.getBuilding() == BuildingType.CITY ? 2 : 1) * getTokenWeight(hex.getNumberToken());
            if (v.getOwnerPlayerId() == actorId) {
                selfPenalty += weight * 3;
            } else {
                Player opponent = state.getPlayerById(v.getOwnerPlayerId());
                int cardsBonus = opponent.getTotalCards() > 0 ? 5 : 0;
                opponentPressure += weight * 2 + cardsBonus;
            }
        }
        return opponentPressure - selfPenalty;
    }

    private static Integer findBestVictimOnHex(GameState state, Board board, int hexId, int actorId) {
        List<Player> candidates = new ArrayList<>();
        for (int vertexId : board.getHex(hexId).getVertexIds()) {
            Integer owner = board.getVertex(vertexId).getOwnerPlayerId();
            if (owner != null && owner != actorId) {
                Player opponent = state.getPlayerById(owner);
                if (!candidates.contains(opponent)) {
                    candidates.add(opponent);
                }
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        candidates.sort(Comparator.comparingInt((Player p) -> p.getTotalCards() > 0 ? 1 : 0)
                .thenComparingInt(Player::getTotalCards)
                .thenComparingInt(Player::getId)
                .reversed());
        return candidates.get(0).getId();
    }

    /**
     * Оценивает, какой станет длина самой длинной дороги игрока, если он построит дорогу на {@code candidateEdgeId},
     * без изменения состояния игрового поля.
     */
    static int simulateLongestRoadWithEdge(Board board, int playerId, int candidateEdgeId) {
        Map<Integer, List<Edge>> adj = new LinkedHashMap<>();
        int count = 0;

        for (Edge edge : board.getEdges().values()) {
            if (Integer.valueOf(playerId).equals(edge.getOwnerPlayerId()) || edge.getId() == candidateEdgeId) {
                count++;
                adj.computeIfAbsent(edge.getVertexA(), k -> new ArrayList<>()).add(edge);
                adj.computeIfAbsent(edge.getVertexB(), k -> new ArrayList<>()).add(edge);
            }
        }
        if (count <= 1) {
            return count;
        }

        int best = 0;
        Set<Integer> visited = new HashSet<>();
        for (int startVertex : adj.keySet()) {
            int len = dfsSimulated(board, startVertex, playerId, adj, visited);
            if (len > best) {
                best = len;
            }
        }
        return best;
    }

    private static int dfsSimulated(Board board,
                                    int currentVertexId,
                                    int playerId,
                                    Map<Integer, List<Edge>> adj,
                                    Set<Integer> visited) {
        List<Edge> outgoing = adj.get(currentVertexId);
        if (outgoing == null || outgoing.isEmpty()) {
            return 0;
        }
        int maxFromHere = 0;
        for (Edge edge : outgoing) {
            if (!visited.add(edge.getId())) {
                continue;
            }
            int nextVertexId = edge.getOtherVertex(currentVertexId);
            Vertex nextVertex = board.getVertex(nextVertexId);
            boolean blocked = nextVertex.isOccupied()
                    && !Integer.valueOf(playerId).equals(nextVertex.getOwnerPlayerId());

            int length = blocked ? 1 : 1 + dfsSimulated(board, nextVertexId, playerId, adj, visited);
            if (length > maxFromHere) {
                maxFromHere = length;
            }
            visited.remove(edge.getId());
        }
        return maxFromHere;
    }

    /**
     * Проверяет, принесёт ли постройка дороги на {@code candidateEdgeId} бонус «Самая длинная дорога» (+2 очка).
     */
    static boolean wouldGainLongestRoad(GameState state, int playerId, int candidateEdgeId) {
        Board board = state.getBoard();
        Integer currentHolder = state.getLongestRoadPlayerId();
        if (Integer.valueOf(playerId).equals(currentHolder)) {
            return false;
        }

        int newLen = simulateLongestRoadWithEdge(board, playerId, candidateEdgeId);
        if (newLen < GameEngine.MIN_LONGEST_ROAD_LENGTH) {
            return false;
        }
        if (currentHolder == null) {
            return true;
        }
        int holderLen = board.calculateLongestRoadLength(currentHolder);
        return newLen > holderLen;
    }
}