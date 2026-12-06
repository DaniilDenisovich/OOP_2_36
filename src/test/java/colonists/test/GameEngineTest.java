package colonists.test;

import colonists.cli.SimpleBotController;
import colonists.engine.GameEngine;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.event.GameEvent;
import colonists.exception.InvalidMoveException;
import colonists.model.Board;
import colonists.model.BuildingType;
import colonists.model.Edge;
import colonists.model.Hex;
import colonists.model.Player;
import colonists.model.PortType;
import colonists.model.Resource;
import colonists.model.Vertex;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameEngineTest {

    private void completeInitialSetupWithBot(GameEngine engine) {
        SimpleBotController bot = new SimpleBotController();
        while (engine.getState().getPhase() == GameState.Phase.INITIAL_SETUP) {
            Player actor = engine.getState().getPlayerById(engine.getExpectedActorId());
            engine.applyMove(bot.chooseMove(engine.getState(), actor));
        }
    }

    private void enterMainActionsPhase(GameEngine engine) {
        completeInitialSetupWithBot(engine);
        int currentId = engine.getState().getCurrentPlayer().getId();
        List<GameEvent> rollEvents = engine.applyMove(new Move.RollDice(currentId));

        if (engine.getState().getPhase() == GameState.Phase.DISCARD_ON_SEVEN) {
            SimpleBotController bot = new SimpleBotController();
            while (engine.getState().getPhase() == GameState.Phase.DISCARD_ON_SEVEN) {
                Player discarder = engine.getState().getPlayerById(engine.getExpectedActorId());
                engine.applyMove(bot.chooseMove(engine.getState(), discarder));
            }
        }
        if (engine.getState().getPhase() == GameState.Phase.MOVE_ROBBER) {
            int currentRobber = engine.getState().getBoard().getRobberHexId();
            int targetHex = engine.getState().getBoard().getHexes().keySet().stream()
                    .filter(id -> id != currentRobber)
                    .findFirst()
                    .orElseThrow();
            engine.applyMove(new Move.MoveRobber(currentId, targetHex, null));
        }

        assertNotNull(rollEvents);
        assertEquals(GameState.Phase.MAIN_ACTIONS, engine.getState().getPhase());
    }

    private void clearHand(Player player) {
        for (Resource r : Resource.values()) {
            int count = player.getResourceCount(r);
            if (count > 0) {
                player.removeResource(r, count);
            }
        }
    }

    private void grantResources(Player player, Map<Resource, Integer> resources) {
        for (Map.Entry<Resource, Integer> entry : resources.entrySet()) {
            player.addResource(entry.getKey(), entry.getValue());
        }
    }

    private int findFreeEdgeConnectedTo(Board board, int vertexId) {
        for (int edgeId : board.getIncidentEdgeIds(vertexId)) {
            if (!board.getEdge(edgeId).isOccupied()) {
                return edgeId;
            }
        }
        throw new IllegalStateException("Нет свободного ребра у узла " + vertexId);
    }

    @Test
    void snakeSetupOrderAndSecondSettlementGrantsResources() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2", "P3"));
        Board board = engine.getState().getBoard();

        int[] expectedOrder = {1, 2, 3, 3, 2, 1};
        int[] candidateVertices = {0, 10, 20, 30, 40, 50};

        for (int i = 0; i < expectedOrder.length; i++) {
            int expectedPlayerId = expectedOrder[i];
            assertEquals(expectedPlayerId, engine.getState().getCurrentPlayer().getId());

            int vId = candidateVertices[i];
            int eId = findFreeEdgeConnectedTo(board, vId);
            engine.applyMove(new Move.SetupSettlementAndRoad(expectedPlayerId, vId, eId));
        }

        assertEquals(GameState.Phase.ROLL_DICE, engine.getState().getPhase());
        assertEquals(1, engine.getState().getCurrentPlayer().getId());

        assertTrue(engine.getState().getPlayerById(3).getTotalCards() > 0);
        assertTrue(engine.getState().getPlayerById(2).getTotalCards() > 0);
        assertTrue(engine.getState().getPlayerById(1).getTotalCards() > 0);
    }

    @Test
    void wrongPlayerDuringSetupThrowsInvalidMoveException() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        assertThrows(InvalidMoveException.class,
                () -> engine.applyMove(new Move.SetupSettlementAndRoad(2, 0, 0)));
    }

    @Test
    void distanceRuleBlocksAdjacentSettlementDuringSetup() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        Board board = engine.getState().getBoard();

        int firstVertex = 5;
        int firstEdge = findFreeEdgeConnectedTo(board, firstVertex);
        engine.applyMove(new Move.SetupSettlementAndRoad(1, firstVertex, firstEdge));

        int adjacentVertex = board.getAdjacentVertexIds(firstVertex).iterator().next();
        int secondEdge = findFreeEdgeConnectedTo(board, adjacentVertex);

        assertThrows(InvalidMoveException.class,
                () -> engine.applyMove(new Move.SetupSettlementAndRoad(2, adjacentVertex, secondEdge)));
    }

    @Test
    void diceRollDistributesSettlementAndCityIncomeAndSkipsRobberHex() {
        long seedForSix = findSeedForDiceSum(6);

        // Партия 1: разбойник стоит на пустыне, выбранный гекс с числом 6 приносит доход
        GameEngine unblocked = new GameEngine(seedForSix, List.of("P1", "P2"));
        completeInitialSetupWithBot(unblocked);
        Board b1 = unblocked.getState().getBoard();
        Hex hex = b1.getHexes().values().stream()
                .filter(h -> !h.isDesert() && h.getNumberToken() == 6)
                .findFirst()
                .orElseThrow();
        int hexId = hex.getId();
        Resource res = hex.getResource();

        List<Integer> freeVertices = hex.getVertexIds().stream()
                .filter(vId -> !b1.getVertex(vId).isOccupied())
                .toList();
        int settlementVertexId = freeVertices.get(0);
        int cityVertexId = freeVertices.get(1);

        b1.getVertex(settlementVertexId).placeBuilding(1, BuildingType.SETTLEMENT);
        b1.getVertex(cityVertexId).placeBuilding(2, BuildingType.CITY);

        int expectedP1FromHex = hexIncomeForPlayer(b1, hexId, 1);
        int expectedP2FromHex = hexIncomeForPlayer(b1, hexId, 2);
        assertTrue(expectedP1FromHex >= 1);
        assertTrue(expectedP2FromHex >= 2);

        int p1BeforeUnblocked = unblocked.getState().getPlayerById(1).getResourceCount(res);
        int p2BeforeUnblocked = unblocked.getState().getPlayerById(2).getResourceCount(res);
        unblocked.applyMove(new Move.RollDice(1));
        int p1GainUnblocked = unblocked.getState().getPlayerById(1).getResourceCount(res) - p1BeforeUnblocked;
        int p2GainUnblocked = unblocked.getState().getPlayerById(2).getResourceCount(res) - p2BeforeUnblocked;

        // Партия 2: то же зерно и постройки, но на этом же гексе стоит разбойник
        GameEngine blocked = new GameEngine(seedForSix, List.of("P1", "P2"));
        completeInitialSetupWithBot(blocked);
        Board b2 = blocked.getState().getBoard();
        b2.getVertex(settlementVertexId).placeBuilding(1, BuildingType.SETTLEMENT);
        b2.getVertex(cityVertexId).placeBuilding(2, BuildingType.CITY);
        b2.setRobberHexId(hexId);

        int p1BeforeBlocked = blocked.getState().getPlayerById(1).getResourceCount(res);
        int p2BeforeBlocked = blocked.getState().getPlayerById(2).getResourceCount(res);
        blocked.applyMove(new Move.RollDice(1));
        int p1GainBlocked = blocked.getState().getPlayerById(1).getResourceCount(res) - p1BeforeBlocked;
        int p2GainBlocked = blocked.getState().getPlayerById(2).getResourceCount(res) - p2BeforeBlocked;

        assertEquals(expectedP1FromHex, p1GainUnblocked - p1GainBlocked);
        assertEquals(expectedP2FromHex, p2GainUnblocked - p2GainBlocked);
    }

    @Test
    void sevenRollRequiresDiscardOverSevenCardsAndMovesRobber() {
        long sevenSeed = findSeedForDiceSum(7);
        GameEngine engine = new GameEngine(sevenSeed, List.of("P1", "P2"));
        completeInitialSetupWithBot(engine);

        Player p1 = engine.getState().getPlayerById(1);
        Player p2 = engine.getState().getPlayerById(2);
        p1.addResource(Resource.WOOD, 10);
        p2.addResource(Resource.BRICK, 10);

        int p1TotalBefore = p1.getTotalCards();
        int p2TotalBefore = p2.getTotalCards();
        int p1ExpectedDiscard = p1TotalBefore / 2;
        int p2ExpectedDiscard = p2TotalBefore / 2;

        engine.applyMove(new Move.RollDice(1));
        assertEquals(GameState.Phase.DISCARD_ON_SEVEN, engine.getState().getPhase());
        assertEquals(1, engine.getExpectedActorId());

        int wrongDiscard = Math.max(1, p1ExpectedDiscard - 1);
        assertThrows(InvalidMoveException.class,
                () -> engine.applyMove(new Move.DiscardCards(1, Map.of(Resource.WOOD, wrongDiscard))));

        Map<Resource, Integer> p1Discard = new EnumMap<>(Resource.class);
        p1Discard.put(Resource.WOOD, p1ExpectedDiscard);
        engine.applyMove(new Move.DiscardCards(1, p1Discard));

        assertEquals(p1TotalBefore - p1ExpectedDiscard, p1.getTotalCards());
        assertEquals(GameState.Phase.DISCARD_ON_SEVEN, engine.getState().getPhase());
        assertEquals(2, engine.getExpectedActorId());

        Map<Resource, Integer> p2Discard = new EnumMap<>(Resource.class);
        p2Discard.put(Resource.BRICK, p2ExpectedDiscard);
        engine.applyMove(new Move.DiscardCards(2, p2Discard));

        assertEquals(p2TotalBefore - p2ExpectedDiscard, p2.getTotalCards());
        assertEquals(GameState.Phase.MOVE_ROBBER, engine.getState().getPhase());
        assertEquals(1, engine.getExpectedActorId());

        int currentRobber = engine.getState().getBoard().getRobberHexId();
        assertThrows(InvalidMoveException.class,
                () -> engine.applyMove(new Move.MoveRobber(1, currentRobber, null)));

        int nextHex = engine.getState().getBoard().getHexes().keySet().stream()
                .filter(id -> id != currentRobber)
                .findFirst()
                .orElseThrow();
        engine.applyMove(new Move.MoveRobber(1, nextHex, null));
        assertEquals(nextHex, engine.getState().getBoard().getRobberHexId());
        assertEquals(GameState.Phase.MAIN_ACTIONS, engine.getState().getPhase());
    }

    @Test
    void buildRoadSettlementAndCitySucceedsAndRejectsWithoutResources() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        enterMainActionsPhase(engine);

        Player p1 = engine.getState().getPlayerById(1);
        Board board = engine.getState().getBoard();

        int nextRoadEdgeId = -1;
        int nextSettlementVertexId = -1;
        for (Edge ownedEdge : board.getEdges().values()) {
            if (!Integer.valueOf(1).equals(ownedEdge.getOwnerPlayerId())) {
                continue;
            }
            int midVertexId = !board.getVertex(ownedEdge.getVertexA()).isOccupied()
                    ? ownedEdge.getVertexA()
                    : ownedEdge.getVertexB();
            for (int candidateEdgeId : board.getIncidentEdgeIds(midVertexId)) {
                Edge candidateEdge = board.getEdge(candidateEdgeId);
                if (candidateEdge.isOccupied()) {
                    continue;
                }
                int farVertexId = candidateEdge.getOtherVertex(midVertexId);
                if (!board.getVertex(farVertexId).isOccupied() && board.isDistanceRuleSatisfied(farVertexId)) {
                    nextRoadEdgeId = candidateEdgeId;
                    nextSettlementVertexId = farVertexId;
                    break;
                }
            }
            if (nextRoadEdgeId != -1) {
                break;
            }
        }
        assertTrue(nextRoadEdgeId != -1, "Должно найтись допустимое ребро и узел для постройки");

        clearHand(p1);
        int roadEdgeToTest = nextRoadEdgeId;
        assertThrows(InvalidMoveException.class, () -> engine.applyMove(new Move.BuildRoad(1, roadEdgeToTest)));

        grantResources(p1, BuildingType.ROAD.getCost());
        engine.applyMove(new Move.BuildRoad(1, nextRoadEdgeId));
        assertEquals(1, board.getEdge(nextRoadEdgeId).getOwnerPlayerId());

        grantResources(p1, BuildingType.SETTLEMENT.getCost());
        engine.applyMove(new Move.BuildSettlement(1, nextSettlementVertexId));
        assertEquals(BuildingType.SETTLEMENT, board.getVertex(nextSettlementVertexId).getBuilding());

        grantResources(p1, BuildingType.CITY.getCost());
        engine.applyMove(new Move.BuildCity(1, nextSettlementVertexId));
        assertEquals(BuildingType.CITY, board.getVertex(nextSettlementVertexId).getBuilding());
    }

    @Test
    void tradeWithBankFourToOneAndPortTwoToOne() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        enterMainActionsPhase(engine);

        Player p1 = engine.getState().getPlayerById(1);
        Board board = engine.getState().getBoard();

        // 1. Обмен с банком по курсу 4:1
        clearHand(p1);
        p1.addResource(Resource.SHEEP, 4);
        assertEquals(4, engine.getBestTradeRate(1, Resource.SHEEP));

        engine.applyMove(new Move.TradeWithBankOrPort(1, Resource.SHEEP, Resource.ORE));
        assertEquals(0, p1.getResourceCount(Resource.SHEEP));
        assertEquals(1, p1.getResourceCount(Resource.ORE));

        assertThrows(InvalidMoveException.class,
                () -> engine.applyMove(new Move.TradeWithBankOrPort(1, Resource.SHEEP, Resource.ORE)));

        // 2. Обмен через реальный ресурсный порт 2:1 на поле
        Vertex portVertex = board.getVertices().values().stream()
                .filter(v -> !v.isOccupied() && v.getPort() != null && v.getPort().getRate() == 2)
                .findFirst()
                .orElseThrow();
        PortType port = portVertex.getPort();
        Resource giveRes = port.getSpecificResource();
        Resource receiveRes = (giveRes == Resource.WHEAT) ? Resource.ORE : Resource.WHEAT;

        portVertex.placeBuilding(1, BuildingType.SETTLEMENT);
        assertEquals(2, engine.getBestTradeRate(1, giveRes));
        assertEquals(port, engine.findBestPortForResource(1, giveRes));

        clearHand(p1);
        p1.addResource(giveRes, 2);
        List<GameEvent> events = engine.applyMove(new Move.TradeWithBankOrPort(1, giveRes, receiveRes));

        assertEquals(0, p1.getResourceCount(giveRes));
        assertEquals(1, p1.getResourceCount(receiveRes));
        assertTrue(events.stream().anyMatch(e -> e instanceof GameEvent.TradeCompleted trade
                && trade.giveAmount() == 2
                && trade.portUsed() == port));
    }

    @Test
    void reachingTargetPointsWinsGameAndBlocksFurtherMoves() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"), 3);
        enterMainActionsPhase(engine);

        Player p1 = engine.getState().getPlayerById(1);
        Board board = engine.getState().getBoard();

        int ownedSettlementId = board.getVertices().values().stream()
                .filter(v -> Integer.valueOf(1).equals(v.getOwnerPlayerId())
                        && v.getBuilding() == BuildingType.SETTLEMENT)
                .mapToInt(Vertex::getId)
                .findFirst()
                .orElseThrow();

        grantResources(p1, BuildingType.CITY.getCost());
        List<GameEvent> events = engine.applyMove(new Move.BuildCity(1, ownedSettlementId));

        assertEquals(GameState.Phase.FINISHED, engine.getState().getPhase());
        assertEquals(1, engine.getState().getWinnerPlayerId());
        assertTrue(events.stream().anyMatch(e -> e instanceof GameEvent.GameWon));

        assertThrows(InvalidMoveException.class, () -> engine.applyMove(new Move.EndTurn(1)));
    }

    @Test
    void fullSimulationWithFixedSeedIsReproducibleAndSilentInEngine() {
        GameEngine engine1 = runAutomatedGame(2026L, 5);
        GameEngine engine2 = runAutomatedGame(2026L, 5);

        assertEquals(GameState.Phase.FINISHED, engine1.getState().getPhase());
        assertNotNull(engine1.getState().getWinnerPlayerId());
        assertEquals(engine1.getState().getWinnerPlayerId(), engine2.getState().getWinnerPlayerId());
        assertEquals(engine1.getState().getPhase(), engine2.getState().getPhase());
        assertEquals(engine1.getState().getMoveHistory().size(), engine2.getState().getMoveHistory().size());

        for (Player p : engine1.getState().getPlayers()) {
            assertEquals(engine1.calculateVictoryPoints(p.getId()), engine2.calculateVictoryPoints(p.getId()));
            assertEquals(p.getHand(), engine2.getState().getPlayerById(p.getId()).getHand());
        }
    }

    @Test
    void endTurnSwitchesActivePlayerAndResetsPhaseToRollDice() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2", "P3"));
        enterMainActionsPhase(engine);

        List<GameEvent> events = engine.applyMove(new Move.EndTurn(1));
        assertEquals(2, engine.getState().getCurrentPlayer().getId());
        assertEquals(GameState.Phase.ROLL_DICE, engine.getState().getPhase());
        assertNotNull(events);
        assertTrue(events.stream().anyMatch(e -> e instanceof GameEvent.TurnEnded));
    }

    @Test
    void invalidMoveInWrongPhaseThrowsInvalidMoveException() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        completeInitialSetupWithBot(engine);
        assertThrows(InvalidMoveException.class, () -> engine.applyMove(new Move.EndTurn(1)));
    }

    @Test
    void invalidPlayerCountThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new GameEngine(1L, List.of("Solo")));
        assertThrows(IllegalArgumentException.class,
                () -> new GameEngine(1L, List.of("P1", "P2", "P3", "P4", "P5")));
    }

    @Test
    void victoryPointsCalculationMatchesBuildingsOnBoard() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        Board board = engine.getState().getBoard();
        board.getVertex(1).placeBuilding(1, BuildingType.SETTLEMENT);
        board.getVertex(4).placeBuilding(1, BuildingType.CITY);

        assertEquals(3, engine.calculateVictoryPoints(1));
        assertEquals(0, engine.calculateVictoryPoints(2));
    }

    @Test
    void tradeSameResourceThrowsInvalidMoveException() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        enterMainActionsPhase(engine);
        engine.getState().getPlayerById(1).addResource(Resource.ORE, 4);

        assertThrows(InvalidMoveException.class,
                () -> engine.applyMove(new Move.TradeWithBankOrPort(1, Resource.ORE, Resource.ORE)));
    }

    private int hexIncomeForPlayer(Board board, int hexId, int playerId) {
        int income = 0;
        for (int vId : board.getHex(hexId).getVertexIds()) {
            Vertex v = board.getVertex(vId);
            if (v.isOccupied() && Integer.valueOf(playerId).equals(v.getOwnerPlayerId())) {
                income += (v.getBuilding() == BuildingType.CITY) ? 2 : 1;
            }
        }
        return income;
    }

    private GameEngine runAutomatedGame(long seed, int pointsToWin) {
        GameEngine engine = new GameEngine(seed, List.of("P1", "P2", "P3"), pointsToWin);
        SimpleBotController bot = new SimpleBotController();
        int safetyCap = 1500;
        int steps = 0;

        while (engine.getState().getPhase() != GameState.Phase.FINISHED && steps < safetyCap) {
            Player actor = engine.getState().getPlayerById(engine.getExpectedActorId());
            Move move = bot.chooseMove(engine.getState(), actor);
            engine.applyMove(move);
            steps++;
        }
        return engine;
    }

    private long findSeedForDiceSum(int desiredSum) {
        for (long candidate = 1L; candidate < 10_000L; candidate++) {
            GameEngine probe = new GameEngine(candidate, List.of("P1", "P2"));
            completeInitialSetupWithBot(probe);
            List<GameEvent> events = probe.applyMove(new Move.RollDice(1));
            for (GameEvent ev : events) {
                if (ev instanceof GameEvent.DiceRolled rolled && rolled.total() == desiredSum) {
                    return candidate;
                }
            }
        }
        throw new IllegalStateException("Не найден seed для суммы кубиков " + desiredSum);
    }
}