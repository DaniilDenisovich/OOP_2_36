package colonists.cli;

import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Board;
import colonists.model.BuildingType;
import colonists.model.Edge;
import colonists.model.Hex;
import colonists.model.Player;
import colonists.model.Resource;
import colonists.model.Vertex;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Базовый бот для автоматического прогона партии на втором этапе.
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
        for (Vertex vertex : board.getVertices().values()) {
            if (vertex.isOccupied() || !isDistanceFree(board, vertex.getId())) {
                continue;
            }
            for (int edgeId : board.getIncidentEdgeIds(vertex.getId())) {
                Edge edge = board.getEdge(edgeId);
                if (!edge.isOccupied()) {
                    return new Move.SetupSettlementAndRoad(playerId, vertex.getId(), edge.getId());
                }
            }
        }
        throw new IllegalStateException("Нет доступных мест для стартовой расстановки игрока #" + playerId);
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

        // 3. Строим дорогу к свободному ребру от своей сети
        if (player.canAfford(BuildingType.ROAD.getCost())) {
            for (Edge e : board.getEdges().values()) {
                if (!e.isOccupied() && canConnectRoad(board, e, playerId)) {
                    return new Move.BuildRoad(playerId, e.getId());
                }
            }
        }

        // 4. Простейший обмен с банком 4:1, если не хватает ресурса на поселение
        if (state.getBank().getCount(Resource.WHEAT) > 0) {
            for (Resource give : Resource.values()) {
                if (give != Resource.WHEAT && player.getResourceCount(give) >= 4) {
                    return new Move.TradeWithBankOrPort(playerId, give, Resource.WHEAT);
                }
            }
        }

        return new Move.EndTurn(playerId);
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