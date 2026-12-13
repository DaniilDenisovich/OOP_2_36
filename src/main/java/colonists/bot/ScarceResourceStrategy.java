package colonists.bot;

import colonists.engine.GameEngine;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Board;
import colonists.model.BuildingType;
import colonists.model.Edge;
import colonists.model.Hex;
import colonists.model.Player;
import colonists.model.PortType;
import colonists.model.Resource;
import colonists.model.Vertex;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Стратегия «По дефицитному ресурсу»: оценивает, каких ресурсов не хватает
 * в руке и в добыче с освоенных гексов, и направляет стартовую расстановку,
 * обмены, постройки и дороги на устранение ресурсного дефицита.
 */
public class ScarceResourceStrategy implements BotStrategy {

    @Override
    public String getStrategyName() {
        return "ScarceResource (По дефицитному ресурсу)";
    }

    @Override
    public Move chooseMove(GameState state, Player player) {
        int playerId = player.getId();
        Board board = state.getBoard();
        Map<Resource, Integer> scarcity = calculateScarcityScores(board, player);

        return switch (state.getPhase()) {
            case INITIAL_SETUP -> chooseSetupMove(board, playerId, scarcity);
            case ROLL_DICE -> new Move.RollDice(playerId);
            case DISCARD_ON_SEVEN -> BotSupport.chooseSmartDiscard(
                    player,
                    Comparator.comparingInt((Resource r) -> scarcity.getOrDefault(r, 0))
                            .thenComparingInt(Resource::ordinal)
            );
            case MOVE_ROBBER -> BotSupport.chooseSmartRobber(state, playerId);
            case MAIN_ACTIONS -> chooseMainAction(state, board, player, playerId, scarcity);
            case FINISHED -> new Move.EndTurn(playerId);
        };
    }

    /**
     * Вычисляет индекс дефицита для каждого ресурса: учитывает нехватку карт
     * для построек и низкую/нулевую доходность игрока по этому ресурсу на карте.
     */
    public Map<Resource, Integer> calculateScarcityScores(Board board, Player player) {
        Map<Resource, Integer> productionPips = new EnumMap<>(Resource.class);
        for (Resource r : Resource.values()) {
            productionPips.put(r, 0);
        }

        int playerId = player.getId();
        for (Hex hex : board.getHexes().values()) {
            if (hex.isDesert()) {
                continue;
            }
            int weight = BotSupport.getTokenWeight(hex.getNumberToken());
            for (int vertexId : hex.getVertexIds()) {
                Vertex v = board.getVertex(vertexId);
                if (Integer.valueOf(playerId).equals(v.getOwnerPlayerId()) && v.getBuilding() != null) {
                    int multiplier = (v.getBuilding() == BuildingType.CITY) ? 2 : 1;
                    productionPips.merge(hex.getResource(), weight * multiplier, Integer::sum);
                }
            }
        }

        Map<Resource, Integer> scarcity = new EnumMap<>(Resource.class);
        for (Resource r : Resource.values()) {
            int requiredForFleet = BuildingType.SETTLEMENT.getCost().getOrDefault(r, 0)
                    + BuildingType.CITY.getCost().getOrDefault(r, 0);
            int handCount = player.getResourceCount(r);
            int handDeficit = Math.max(0, requiredForFleet - handCount);
            int incomeGap = Math.max(0, 7 - productionPips.get(r));

            int score = handDeficit * 10 + incomeGap * 4 - handCount * 2;
            scarcity.put(r, score);
        }
        return scarcity;
    }

    private Move chooseSetupMove(Board board, int playerId, Map<Resource, Integer> scarcity) {
        Comparator<Vertex> scarcityVertexComparator = Comparator
                .comparingInt((Vertex v) -> scoreVertexForScarcity(board, v, scarcity))
                .thenComparingInt(v -> BotSupport.evaluateVertexProduction(board, v.getId()))
                .thenComparingInt(Vertex::getId);

        Vertex bestVertex = board.getVertices().values().stream()
                .filter(v -> !v.isOccupied() && board.isDistanceRuleSatisfied(v.getId()))
                .filter(v -> BotSupport.hasFreeIncidentEdge(board, v.getId()))
                .max(scarcityVertexComparator)
                .orElseThrow(() -> new IllegalStateException(
                        "Нет доступных мест для стартовой расстановки игрока #" + playerId));

        int edgeId = BotSupport.findFirstFreeIncidentEdge(board, bestVertex.getId());
        return new Move.SetupSettlementAndRoad(playerId, bestVertex.getId(), edgeId);
    }

    private Move chooseMainAction(GameState state,
                                  Board board,
                                  Player player,
                                  int playerId,
                                  Map<Resource, Integer> scarcity) {
        // 1. Строим новое поселение на узле, закрывающем самые дефицитные ресурсы и порты
        if (player.canAfford(BuildingType.SETTLEMENT.getCost())) {
            List<Vertex> availableVertices = BotSupport.getAvailableSettlementVertices(board, playerId);
            if (!availableVertices.isEmpty()) {
                Vertex bestSpot = availableVertices.stream()
                        .max(Comparator.comparingInt((Vertex v) -> scoreVertexForScarcity(board, v, scarcity))
                                .thenComparingInt(Vertex::getId))
                        .orElseThrow();
                return new Move.BuildSettlement(playerId, bestSpot.getId());
            }
        }

        // 2. Улучшаем до города то поселение, которое удвоит добычу самых дефицитных ресурсов
        if (player.canAfford(BuildingType.CITY.getCost())) {
            List<Vertex> settlements = BotSupport.getOwnedSettlements(board, playerId);
            if (!settlements.isEmpty()) {
                Vertex bestSettlement = settlements.stream()
                        .max(Comparator.comparingInt((Vertex v) -> scoreVertexForScarcity(board, v, scarcity))
                                .thenComparingInt(Vertex::getId))
                        .orElseThrow();
                return new Move.BuildCity(playerId, bestSettlement.getId());
            }
        }

        // 3. Вымениваем избыточный ресурс на самый дефицитный по лучшему курсу порта/банка
        Move tradeMove = chooseScarceResourceTrade(state, board, player, playerId, scarcity);
        if (tradeMove != null) {
            return tradeMove;
        }

        // 4. Строим дорогу к узлу с дефицитными ресурсами или портом
        if (player.canAfford(BuildingType.ROAD.getCost())) {
            List<Edge> roadCandidates = BotSupport.getAvailableRoadEdges(board, playerId);
            if (!roadCandidates.isEmpty()) {
                Edge bestRoad = roadCandidates.stream()
                        .max(Comparator.comparingInt((Edge e) -> scoreRoadForScarcity(board, e, scarcity))
                                .thenComparingInt(Edge::getId))
                        .orElseThrow();
                if (scoreRoadForScarcity(board, bestRoad, scarcity) > 0) {
                    return new Move.BuildRoad(playerId, bestRoad.getId());
                }
            }
        }

        return new Move.EndTurn(playerId);
    }

    private Move chooseScarceResourceTrade(GameState state,
                                           Board board,
                                           Player player,
                                           int playerId,
                                           Map<Resource, Integer> scarcity) {
        Map<Resource, Integer> targetCost = BotSupport.hasOwnedSettlement(board, playerId)
                && BotSupport.getAvailableSettlementVertices(board, playerId).isEmpty()
                ? BuildingType.CITY.getCost()
                : BuildingType.SETTLEMENT.getCost();

        Resource mostScarceNeeded = List.of(Resource.values()).stream()
                .filter(r -> player.getResourceCount(r) < targetCost.getOrDefault(r, 0))
                .filter(r -> state.getBank().getCount(r) > 0)
                .max(Comparator.comparingInt((Resource r) -> scarcity.getOrDefault(r, 0))
                        .thenComparingInt(r -> -r.ordinal()))
                .orElse(null);

        if (mostScarceNeeded == null) {
            return null;
        }

        return List.of(Resource.values()).stream()
                .filter(give -> give != mostScarceNeeded)
                .filter(give -> {
                    int rate = board.getBestTradeRate(playerId, give, GameEngine.BANK_TRADE_RATE);
                    int surplus = player.getResourceCount(give) - targetCost.getOrDefault(give, 0);
                    return surplus >= rate;
                })
                .min(Comparator.comparingInt((Resource give) -> scarcity.getOrDefault(give, 0))
                        .thenComparingInt(give -> board.getBestTradeRate(playerId, give, GameEngine.BANK_TRADE_RATE)))
                .map(give -> (Move) new Move.TradeWithBankOrPort(playerId, give, mostScarceNeeded))
                .orElse(null);
    }

    private int scoreVertexForScarcity(Board board, Vertex vertex, Map<Resource, Integer> scarcity) {
        int score = 0;
        Set<Resource> covered = EnumSet.noneOf(Resource.class);

        for (Hex hex : board.getHexes().values()) {
            if (!hex.isDesert() && hex.getVertexIds().contains(vertex.getId())) {
                Resource res = hex.getResource();
                int weight = BotSupport.getTokenWeight(hex.getNumberToken());
                score += weight * Math.max(1, scarcity.getOrDefault(res, 0));
                covered.add(res);
            }
        }

        // Бонус за разнообразие ресурсов на узле
        score += covered.size() * 12;

        PortType port = vertex.getPort();
        if (port != null) {
            if (port.getSpecificResource() == null) {
                score += 18;
            } else {
                score += Math.max(8, scarcity.getOrDefault(port.getSpecificResource(), 0));
            }
        }
        return score;
    }

    private int scoreRoadForScarcity(Board board, Edge edge, Map<Resource, Integer> scarcity) {
        int bestEndpointScore = 0;
        int[] endpoints = {edge.getVertexA(), edge.getVertexB()};
        for (int vId : endpoints) {
            Vertex v = board.getVertex(vId);
            if (!v.isOccupied() && board.isDistanceRuleSatisfied(vId)) {
                int endpointScore = scoreVertexForScarcity(board, v, scarcity);
                if (endpointScore > bestEndpointScore) {
                    bestEndpointScore = endpointScore;
                }
            }
        }
        return bestEndpointScore;
    }
}