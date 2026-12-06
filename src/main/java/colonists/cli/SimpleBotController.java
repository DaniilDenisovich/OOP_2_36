package colonists.cli;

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

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Бот для автоматического прогона партии: выбирает стартовые узлы по числу соседних гексов,
 * строит доступные объекты и при возможности меняет лишние ресурсы на недостающие.
 */
public class SimpleBotController implements GameController {

    @Override
    public Move chooseMove(GameState state, Player player) {
        int playerId = player.getId();
        Board board = state.getBoard();

        return switch (state.getPhase()) {
            case INITIAL_SETUP -> chooseSetupMove(board, playerId);
            case ROLL_DICE -> new Move.RollDice(playerId);
            case DISCARD_ON_SEVEN -> chooseDiscardMove(player);
            case MOVE_ROBBER -> chooseRobberMove(board, playerId);
            case MAIN_ACTIONS -> chooseMainAction(state, board, player, playerId);
            case FINISHED -> new Move.EndTurn(playerId);
        };
    }

    private Move chooseSetupMove(Board board, int playerId) {
        Vertex bestVertex = board.getVertices().values().stream()
                .filter(v -> !v.isOccupied() && isDistanceFree(board, v.getId()))
                .filter(v -> hasFreeIncidentEdge(board, v.getId()))
                .max(Comparator.comparingInt((Vertex v) -> countResourceHexes(board, v.getId()))
                        .thenComparingInt(Vertex::getId))
                .orElseThrow(() -> new IllegalStateException(
                        "Нет доступных мест для стартовой расстановки игрока #" + playerId));

        for (int edgeId : board.getIncidentEdgeIds(bestVertex.getId())) {
            Edge edge = board.getEdge(edgeId);
            if (!edge.isOccupied()) {
                return new Move.SetupSettlementAndRoad(playerId, bestVertex.getId(), edge.getId());
            }
        }
        throw new IllegalStateException("Нет свободного ребра у узла #" + bestVertex.getId());
    }

    private Move chooseDiscardMove(Player player) {
        int toDiscard = player.getTotalCards() / 2;
        Map<Resource, Integer> discard = new EnumMap<>(Resource.class);
        int remaining = toDiscard;

        for (Resource res : Resource.values()) {
            int have = player.getResourceCount(res);
            int take = Math.min(have, remaining);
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

    private Move chooseRobberMove(Board board, int playerId) {
        int currentHexId = board.getRobberHexId();
        int targetHexId = board.getHexes().keySet().stream()
                .filter(id -> id != currentHexId)
                .findFirst()
                .orElseThrow();

        Integer victimId = findVictimOnHex(board, targetHexId, playerId);
        return new Move.MoveRobber(playerId, targetHexId, victimId);
    }

    private Move chooseMainAction(GameState state, Board board, Player player, int playerId) {
        // 1. Улучшаем своё поселение до города, если хватает ресурсов
        if (player.canAfford(BuildingType.CITY.getCost())) {
            for (Vertex v : board.getVertices().values()) {
                if (Integer.valueOf(playerId).equals(v.getOwnerPlayerId())
                        && v.getBuilding() == BuildingType.SETTLEMENT) {
                    return new Move.BuildCity(playerId, v.getId());
                }
            }
        }

        // 2. Строим новое поселение, если есть ресурсы и свободный узел у своей дороги
        if (player.canAfford(BuildingType.SETTLEMENT.getCost())) {
            for (Vertex v : board.getVertices().values()) {
                if (!v.isOccupied() && isDistanceFree(board, v.getId())
                        && hasIncidentRoad(board, v.getId(), playerId)) {
                    return new Move.BuildSettlement(playerId, v.getId());
                }
            }
        }

        // 3. Пробуем выменять недостающий ресурс для города или поселения
        Move tradeMove = findHelpfulTrade(state, player, playerId);
        if (tradeMove != null) {
            return tradeMove;
        }

        // 4. Строим дорогу к свободному ребру от своей сети
        if (player.canAfford(BuildingType.ROAD.getCost())) {
            for (Edge e : board.getEdges().values()) {
                if (!e.isOccupied() && canConnectRoad(board, e, playerId)) {
                    return new Move.BuildRoad(playerId, e.getId());
                }
            }
        }

        return new Move.EndTurn(playerId);
    }

    private Move findHelpfulTrade(GameState state, Player player, int playerId) {
        Map<Resource, Integer> targetCost = hasOwnedSettlement(state.getBoard(), playerId)
                ? BuildingType.CITY.getCost()
                : BuildingType.SETTLEMENT.getCost();

        for (Resource needed : Resource.values()) {
            int required = targetCost.getOrDefault(needed, 0);
            int have = player.getResourceCount(needed);
            if (have < required && state.getBank().getCount(needed) > 0) {
                for (Resource give : Resource.values()) {
                    if (give == needed) {
                        continue;
                    }
                    int rate = estimateTradeRate(state, playerId, give);
                    int surplus = player.getResourceCount(give) - targetCost.getOrDefault(give, 0);
                    if (surplus >= rate) {
                        return new Move.TradeWithBankOrPort(playerId, give, needed);
                    }
                }
            }
        }
        return null;
    }

    private int estimateTradeRate(GameState state, int playerId, Resource giveResource) {
        int bestRate = GameEngine.BANK_TRADE_RATE;
        for (Vertex v : state.getBoard().getVertices().values()) {
            if (v.getPort() != null && v.isOccupied()
                    && Integer.valueOf(playerId).equals(v.getOwnerPlayerId())
                    && v.getPort().supports(giveResource)
                    && v.getPort().getRate() < bestRate) {
                bestRate = v.getPort().getRate();
            }
        }
        return bestRate;
    }

    private boolean hasOwnedSettlement(Board board, int playerId) {
        for (Vertex v : board.getVertices().values()) {
            if (Integer.valueOf(playerId).equals(v.getOwnerPlayerId())
                    && v.getBuilding() == BuildingType.SETTLEMENT) {
                return true;
            }
        }
        return false;
    }

    private int countResourceHexes(Board board, int vertexId) {
        int count = 0;
        for (Hex hex : board.getHexes().values()) {
            if (!hex.isDesert() && hex.getVertexIds().contains(vertexId)) {
                count++;
            }
        }
        return count;
    }

    private boolean hasFreeIncidentEdge(Board board, int vertexId) {
        for (int edgeId : board.getIncidentEdgeIds(vertexId)) {
            if (!board.getEdge(edgeId).isOccupied()) {
                return true;
            }
        }
        return false;
    }

    private Integer findVictimOnHex(Board board, int hexId, int actorId) {
        Hex hex = board.getHex(hexId);
        for (int vertexId : hex.getVertexIds()) {
            Vertex v = board.getVertex(vertexId);
            Integer owner = v.getOwnerPlayerId();
            if (owner != null && owner != actorId) {
                return owner;
            }
        }
        return null;
    }

    private boolean isDistanceFree(Board board, int vertexId) {
        for (int neighborId : board.getAdjacentVertexIds(vertexId)) {
            if (board.getVertex(neighborId).isOccupied()) {
                return false;
            }
        }
        return true;
    }

    private boolean hasIncidentRoad(Board board, int vertexId, int playerId) {
        for (int edgeId : board.getIncidentEdgeIds(vertexId)) {
            if (Integer.valueOf(playerId).equals(board.getEdge(edgeId).getOwnerPlayerId())) {
                return true;
            }
        }
        return false;
    }

    private boolean canConnectRoad(Board board, Edge edge, int playerId) {
        int[] ends = {edge.getVertexA(), edge.getVertexB()};
        for (int vId : ends) {
            Vertex v = board.getVertex(vId);
            if (Integer.valueOf(playerId).equals(v.getOwnerPlayerId())) {
                return true;
            }
            if (v.isOccupied() && !Integer.valueOf(playerId).equals(v.getOwnerPlayerId())) {
                continue;
            }
            for (int incEdgeId : board.getIncidentEdgeIds(vId)) {
                if (incEdgeId != edge.getId()
                        && Integer.valueOf(playerId).equals(board.getEdge(incEdgeId).getOwnerPlayerId())) {
                    return true;
                }
            }
        }
        return false;
    }
}