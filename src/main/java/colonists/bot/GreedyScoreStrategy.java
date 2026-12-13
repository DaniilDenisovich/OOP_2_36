package colonists.bot;

import colonists.engine.GameEngine;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Board;
import colonists.model.BuildingType;
import colonists.model.Edge;
import colonists.model.Player;
import colonists.model.Resource;
import colonists.model.Vertex;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Стратегия «Жадная по очкам»: стремится максимально быстро набирать победные очки
 * за счёт городов, поселений, перехвата бонуса «Самая длинная дорога» и целевых обменов.
 */
public class GreedyScoreStrategy implements BotStrategy {

    @Override
    public String getStrategyName() {
        return "GreedyScore (Жадная по очкам)";
    }

    @Override
    public Move chooseMove(GameState state, Player player) {
        int playerId = player.getId();
        Board board = state.getBoard();

        return switch (state.getPhase()) {
            case INITIAL_SETUP -> chooseSetupMove(board, playerId);
            case ROLL_DICE -> new Move.RollDice(playerId);
            case DISCARD_ON_SEVEN -> BotSupport.chooseSmartDiscard(
                    player,
                    Comparator.comparingInt(this::resourceUtilityForPoints)
                            .thenComparingInt(Resource::ordinal)
            );
            case MOVE_ROBBER -> BotSupport.chooseSmartRobber(state, playerId);
            case MAIN_ACTIONS -> chooseMainAction(state, board, player, playerId);
            case FINISHED -> new Move.EndTurn(playerId);
        };
    }

    private Move chooseSetupMove(Board board, int playerId) {
        Comparator<Vertex> setupComparator = Comparator
                .comparingInt((Vertex v) -> BotSupport.evaluateVertexProduction(board, v.getId()))
                .thenComparingInt(v -> BotSupport.countResourceHexes(board, v.getId()))
                .thenComparingInt(Vertex::getId);

        Vertex bestVertex = board.getVertices().values().stream()
                .filter(v -> !v.isOccupied() && board.isDistanceRuleSatisfied(v.getId()))
                .filter(v -> BotSupport.hasFreeIncidentEdge(board, v.getId()))
                .max(setupComparator)
                .orElseThrow(() -> new IllegalStateException(
                        "Нет доступных мест для стартовой расстановки игрока #" + playerId));

        int edgeId = BotSupport.findFirstFreeIncidentEdge(board, bestVertex.getId());
        return new Move.SetupSettlementAndRoad(playerId, bestVertex.getId(), edgeId);
    }

    private Move chooseMainAction(GameState state, Board board, Player player, int playerId) {
        // 1. Приоритет №1: строим город на самом доходном поселении (+1 ПО и удвоение дохода)
        if (player.canAfford(BuildingType.CITY.getCost())) {
            List<Vertex> settlements = BotSupport.getOwnedSettlements(board, playerId);
            if (!settlements.isEmpty()) {
                Vertex bestSettlement = settlements.stream()
                        .max(Comparator.comparingInt((Vertex v) -> BotSupport.evaluateVertexProduction(board, v.getId()))
                                .thenComparingInt(Vertex::getId))
                        .orElseThrow();
                return new Move.BuildCity(playerId, bestSettlement.getId());
            }
        }

        // 2. Приоритет №2: строим новое поселение на самом доходном свободном узле (+1 ПО)
        if (player.canAfford(BuildingType.SETTLEMENT.getCost())) {
            List<Vertex> availableVertices = BotSupport.getAvailableSettlementVertices(board, playerId);
            if (!availableVertices.isEmpty()) {
                Vertex bestSpot = availableVertices.stream()
                        .max(Comparator.comparingInt((Vertex v) -> BotSupport.evaluateVertexProduction(board, v.getId()))
                                .thenComparingInt(Vertex::getId))
                        .orElseThrow();
                return new Move.BuildSettlement(playerId, bestSpot.getId());
            }
        }

        // 3. Приоритет №3: дорога, которая сразу приносит бонус «Самая длинная дорога» (+2 ПО)
        if (player.canAfford(BuildingType.ROAD.getCost())) {
            List<Edge> roadCandidates = BotSupport.getAvailableRoadEdges(board, playerId);
            for (Edge edge : roadCandidates) {
                if (BotSupport.wouldGainLongestRoad(state, playerId, edge.getId())) {
                    return new Move.BuildRoad(playerId, edge.getId());
                }
            }
        }

        // 4. Приоритет №4: обмениваем излишки на недостающий ресурс для ближайшей постройки с ПО
        Move tradeMove = chooseGreedyTrade(state, board, player, playerId);
        if (tradeMove != null) {
            return tradeMove;
        }

        // 5. Приоритет №5: строим дорогу к перспективному узлу для следующего поселения
        if (player.canAfford(BuildingType.ROAD.getCost())) {
            List<Edge> roadCandidates = BotSupport.getAvailableRoadEdges(board, playerId);
            if (!roadCandidates.isEmpty()) {
                Edge bestRoad = roadCandidates.stream()
                        .max(Comparator.comparingInt((Edge e) -> scoreRoadForExpansion(state, board, playerId, e))
                                .thenComparingInt(Edge::getId))
                        .orElseThrow();
                if (scoreRoadForExpansion(state, board, playerId, bestRoad) > 0) {
                    return new Move.BuildRoad(playerId, bestRoad.getId());
                }
            }
        }

        return new Move.EndTurn(playerId);
    }

    private Move chooseGreedyTrade(GameState state, Board board, Player player, int playerId) {
        Map<Resource, Integer> targetCost = chooseNearestPointTarget(board, player, playerId);

        Resource needed = List.of(Resource.values()).stream()
                .filter(r -> player.getResourceCount(r) < targetCost.getOrDefault(r, 0))
                .filter(r -> state.getBank().getCount(r) > 0)
                .min(Comparator.comparingInt((Resource r) -> targetCost.getOrDefault(r, 0) - player.getResourceCount(r))
                        .thenComparingInt(Resource::ordinal))
                .orElse(null);

        if (needed == null) {
            return null;
        }

        return List.of(Resource.values()).stream()
                .filter(give -> give != needed)
                .filter(give -> {
                    int rate = board.getBestTradeRate(playerId, give, GameEngine.BANK_TRADE_RATE);
                    int surplus = player.getResourceCount(give) - targetCost.getOrDefault(give, 0);
                    return surplus >= rate;
                })
                .min(Comparator.comparingInt((Resource give) ->
                                board.getBestTradeRate(playerId, give, GameEngine.BANK_TRADE_RATE))
                        .thenComparingInt((Resource give) -> -player.getResourceCount(give)))
                .map(give -> (Move) new Move.TradeWithBankOrPort(playerId, give, needed))
                .orElse(null);
    }

    private Map<Resource, Integer> chooseNearestPointTarget(Board board, Player player, int playerId) {
        boolean canBuildSettlementNow = !BotSupport.getAvailableSettlementVertices(board, playerId).isEmpty();
        boolean hasSettlementToUpgrade = BotSupport.hasOwnedSettlement(board, playerId);

        if (hasSettlementToUpgrade && !canBuildSettlementNow) {
            return BuildingType.CITY.getCost();
        }
        if (hasSettlementToUpgrade) {
            int missingCity = missingCardsCount(player, BuildingType.CITY.getCost());
            int missingSettlement = missingCardsCount(player, BuildingType.SETTLEMENT.getCost());
            return (missingCity <= missingSettlement)
                    ? BuildingType.CITY.getCost()
                    : BuildingType.SETTLEMENT.getCost();
        }
        return BuildingType.SETTLEMENT.getCost();
    }

    private int missingCardsCount(Player player, Map<Resource, Integer> cost) {
        int missing = 0;
        for (Map.Entry<Resource, Integer> entry : cost.entrySet()) {
            missing += Math.max(0, entry.getValue() - player.getResourceCount(entry.getKey()));
        }
        return missing;
    }

    private int scoreRoadForExpansion(GameState state, Board board, int playerId, Edge edge) {
        int score = 0;
        int[] endpoints = {edge.getVertexA(), edge.getVertexB()};
        for (int vId : endpoints) {
            Vertex v = board.getVertex(vId);
            if (!v.isOccupied() && board.isDistanceRuleSatisfied(vId)) {
                score += 20 + BotSupport.evaluateVertexProduction(board, vId);
            }
        }
        int newRoadLen = BotSupport.simulateLongestRoadWithEdge(board, playerId, edge.getId());
        int currentRoadLen = board.calculateLongestRoadLength(playerId);
        if (newRoadLen > currentRoadLen) {
            score += 8;
        }
        if (BotSupport.wouldGainLongestRoad(state, playerId, edge.getId())) {
            score += 50;
        }
        return score;
    }

    private int resourceUtilityForPoints(Resource resource) {
        return switch (resource) {
            case WHEAT -> 5;
            case ORE -> 4;
            case WOOD, BRICK -> 3;
            case SHEEP -> 2;
        };
    }
}