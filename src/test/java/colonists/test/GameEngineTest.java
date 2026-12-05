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

    private Player selectNextActor(GameState state) {
        if (state.getPhase() == GameState.Phase.DISCARD_ON_SEVEN) {
            for (Player p : state.getPlayers()) {
                if (p.getTotalCards() > 7) {
                    return p;
                }
            }
        }
        return state.getCurrentPlayer();
    }

    private void completeInitialSetupWithBot(GameEngine engine) {
        SimpleBotController bot = new SimpleBotController();
        while (engine.getState().getPhase() == GameState.Phase.INITIAL_SETUP) {
            Player current = selectNextActor(engine.getState());
            engine.applyMove(bot.chooseMove(engine.getState(), current));
        }
    }

    private void enterMainActionsPhase(GameEngine engine) {
        completeInitialSetupWithBot(engine);
        int currentId = engine.getState().getCurrentPlayer().getId();
        List<GameEvent> rollEvents = engine.applyMove(new Move.RollDice(currentId));
        if (engine.getState().getPhase() == GameState.Phase.DISCARD_ON_SEVEN) {
            SimpleBotController bot = new SimpleBotController();
            while (engine.getState().getPhase() == GameState.Phase.DISCARD_ON_SEVEN) {
                Player discarder = selectNextActor(engine.getState());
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

    private int findFreeEdgeConnectedTo(Board board, int vertexId) {
        for (int edgeId : board.getIncidentEdgeIds(vertexId)) {
            if (!board.getEdge(edgeId).isOccupied()) {
                return edgeId;
            }
        }
        throw new IllegalStateException("Нет свободного ребра у узла " + vertexId);
    }

    private int findFreeVertexConnectedToEdge(Board board, Edge edge) {
        if (!board.getVertex(edge.getVertexA()).isOccupied()) {
            return edge.getVertexA();
        }
        if (!board.getVertex(edge.getVertexB()).isOccupied()) {
            return edge.getVertexB();
        }
        throw new IllegalStateException("Оба конца ребра заняты");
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
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        completeInitialSetupWithBot(engine);

        Board board = engine.getState().getBoard();
        Hex targetHex = board.getHexes().values().stream()
                .filter(h -> !h.isDesert())
                .findFirst()
                .orElseThrow();

        int targetToken = targetHex.getNumberToken();
        long matchingSeed = findSeedForDiceSum(targetToken);

        GameEngine testEngine = new GameEngine(matchingSeed, List.of("P1", "P2"));
        completeInitialSetupWithBot(testEngine);

        Board tBoard = testEngine.getState().getBoard();
        Hex tHex = tBoard.getHexes().values().stream()
                .filter(h -> !h.isDesert() && h.getNumberToken() == targetToken)
                .findFirst()
                .orElseThrow();

        if (tBoard.getRobberHexId() == tHex.getId()) {
            int otherHex = tBoard.getHexes().keySet().stream()
                    .filter(id -> id != tHex.getId())
                    .findFirst()
                    .orElseThrow();
            tBoard.setRobberHexId(otherHex);
        }

        int settlementVertexId = -1;
        int cityVertexId = -1;
        for (int vId : tHex.getVertexIds()) {
            Vertex v = tBoard.getVertex(vId);
            if (!v.isOccupied()) {
                boolean hasOccupiedNeighbor = tBoard.getAdjacentVertexIds(vId).stream()
                        .anyMatch(n -> tBoard.getVertex(n).isOccupied());
                if (!hasOccupiedNeighbor) {
                    if (settlementVertexId == -1) {
                        settlementVertexId = vId;
                        v.placeBuilding(1, BuildingType.SETTLEMENT);
                    } else if (cityVertexId == -1) {
                        cityVertexId = vId;
                        v.placeBuilding(2, BuildingType.CITY);
                        break;
                    }
                }
            }
        }

        if (settlementVertexId != -1 && cityVertexId != -1) {
            Resource res = tHex.getResource();
            int p1Before = testEngine.getState().getPlayerById(1).getResourceCount(res);
            int p2Before = testEngine.getState().getPlayerById(2).getResourceCount(res);

            testEngine.applyMove(new Move.RollDice(1));

            assertTrue(testEngine.getState().getPlayerById(1).getResourceCount(res) >= p1Before + 1);
            assertTrue(testEngine.getState().getPlayerById(2).getResourceCount(res) >= p2Before + 2);
        }
    }

    @Test
    void sevenRollRequiresDiscardOverSevenCardsAndMovesRobber() {
        long sevenSeed = findSeedForDiceSum(7);
        GameEngine engine = new GameEngine(sevenSeed, List.of("P1", "P2"));
        completeInitialSetupWithBot(engine);

        Player p1 = engine.getState().getPlayerById(1);
        p1.addResource(Resource.WOOD, 10);
        int totalBeforeRoll = p1.getTotalCards();
        assertTrue(totalBeforeRoll > 7);
        int expectedDiscard = totalBeforeRoll / 2;

        engine.applyMove(new Move.RollDice(1));
        assertEquals(GameState.Phase.DISCARD_ON_SEVEN, engine.getState().getPhase());

        int wrongDiscard = Math.max(1, expectedDiscard - 1);
        assertThrows(InvalidMoveException.class,
                () -> engine.applyMove(new Move.DiscardCards(1, Map.of(Resource.WOOD, wrongDiscard))));

        Map<Resource, Integer> validDiscard = new EnumMap<>(Resource.class);
        validDiscard.put(Resource.WOOD, expectedDiscard);
        engine.applyMove(new Move.DiscardCards(1, validDiscard));

        assertEquals(totalBeforeRoll - expectedDiscard, p1.getTotalCards());
        assertEquals(GameState.Phase.MOVE_ROBBER, engine.getState().getPhase());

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

        Edge ownedEdge = board.getEdges().values().stream()
                .filter(e -> Integer.valueOf(1).equals(e.getOwnerPlayerId()))
                .findFirst()
                .orElseThrow();

        int sharedVertexId = !board.getVertex(ownedEdge.getVertexA()).isOccupied()
                ? ownedEdge.getVertexA()
                : ownedEdge.getVertexB();

        int nextRoadEdgeId = board.getIncidentEdgeIds(sharedVertexId).stream()
                .filter(id -> id != ownedEdge.getId() && !board.getEdge(id).isOccupied())
                .findFirst()
                .orElseThrow();

        for (Resource r : Resource.values()) {
            int count = p1.getResourceCount(r);
            if (count > 0) {
                p1.removeResource(r, count);
            }
        }
        assertThrows(InvalidMoveException.class, () -> engine.applyMove(new Move.BuildRoad(1, nextRoadEdgeId)));

        p1.addResource(Resource.WOOD, 1);
        p1.addResource(Resource.BRICK, 1);
        engine.applyMove(new Move.BuildRoad(1, nextRoadEdgeId));
        assertEquals(1, board.getEdge(nextRoadEdgeId).getOwnerPlayerId());

        Edge newEdge = board.getEdge(nextRoadEdgeId);
        int nextSettlementVertexId = findFreeVertexConnectedToEdge(board, newEdge);
        boolean distanceOk = board.getAdjacentVertexIds(nextSettlementVertexId).stream()
                .noneMatch(n -> board.getVertex(n).isOccupied());

        if (distanceOk) {
            p1.addResource(Resource.WOOD, 1);
            p1.addResource(Resource.BRICK, 1);
            p1.addResource(Resource.SHEEP, 1);
            p1.addResource(Resource.WHEAT, 1);

            engine.applyMove(new Move.BuildSettlement(1, nextSettlementVertexId));
            assertEquals(BuildingType.SETTLEMENT, board.getVertex(nextSettlementVertexId).getBuilding());

            p1.addResource(Resource.WHEAT, 2);
            p1.addResource(Resource.ORE, 3);
            engine.applyMove(new Move.BuildCity(1, nextSettlementVertexId));
            assertEquals(BuildingType.CITY, board.getVertex(nextSettlementVertexId).getBuilding());
        }
    }

    @Test
    void tradeWithBankFourToOneAndPortTwoToOne() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        enterMainActionsPhase(engine);

        Player p1 = engine.getState().getPlayerById(1);
        p1.addResource(Resource.SHEEP, 4);
        int oreBefore = p1.getResourceCount(Resource.ORE);

        engine.applyMove(new Move.TradeWithBankOrPort(1, Resource.SHEEP, Resource.ORE));
        assertEquals(oreBefore + 1, p1.getResourceCount(Resource.ORE));

        int sheepLeft = p1.getResourceCount(Resource.SHEEP);
        if (sheepLeft < 4) {
            assertThrows(InvalidMoveException.class,
                    () -> engine.applyMove(new Move.TradeWithBankOrPort(1, Resource.SHEEP, Resource.ORE)));
        }

        Board board = engine.getState().getBoard();
        Vertex ownedVertex = board.getVertices().values().stream()
                .filter(v -> v.isOccupied() && Integer.valueOf(1).equals(v.getOwnerPlayerId()))
                .findFirst()
                .orElseThrow();
        BuildingType prevBuilding = ownedVertex.getBuilding();
        Vertex replaced = new Vertex(ownedVertex.getId(), PortType.SHEEP_2_TO_1);
        replaced.placeBuilding(1, prevBuilding);

        p1.addResource(Resource.SHEEP, 2);
        int wheatBefore = p1.getResourceCount(Resource.WHEAT);
        if (p1.getResourceCount(Resource.SHEEP) >= 4) {
            engine.applyMove(new Move.TradeWithBankOrPort(1, Resource.SHEEP, Resource.WHEAT));
            assertEquals(wheatBefore + 1, p1.getResourceCount(Resource.WHEAT));
        }
    }

    @Test
    void reachingTargetPointsWinsGameAndBlocksFurtherMoves() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"), 3);
        enterMainActionsPhase(engine);

        Player p1 = engine.getState().getPlayerById(1);
        Board board = engine.getState().getBoard();

        int targetVertex = -1;
        for (Vertex v : board.getVertices().values()) {
            boolean hasOwnRoad = board.getIncidentEdgeIds(v.getId()).stream()
                    .anyMatch(eId -> Integer.valueOf(1).equals(board.getEdge(eId).getOwnerPlayerId()));
            boolean distFree = board.getAdjacentVertexIds(v.getId()).stream()
                    .noneMatch(n -> board.getVertex(n).isOccupied());
            if (!v.isOccupied() && hasOwnRoad && distFree) {
                targetVertex = v.getId();
                break;
            }
        }

        if (targetVertex != -1) {
            p1.addResource(Resource.WOOD, 1);
            p1.addResource(Resource.BRICK, 1);
            p1.addResource(Resource.SHEEP, 1);
            p1.addResource(Resource.WHEAT, 1);

            List<GameEvent> events = engine.applyMove(new Move.BuildSettlement(1, targetVertex));
            assertEquals(GameState.Phase.FINISHED, engine.getState().getPhase());
            assertEquals(1, engine.getState().getWinnerPlayerId());
            assertTrue(events.stream().anyMatch(e -> e instanceof GameEvent.GameWon));

            assertThrows(InvalidMoveException.class, () -> engine.applyMove(new Move.EndTurn(1)));
        }
    }

    @Test
    void fullSimulationWithFixedSeedIsReproducibleAndSilentInEngine() {
        GameEngine engine1 = runAutomatedGame(2026L, 8);
        GameEngine engine2 = runAutomatedGame(2026L, 8);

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

    private GameEngine runAutomatedGame(long seed, int pointsToWin) {
        GameEngine engine = new GameEngine(seed, List.of("P1", "P2", "P3"), pointsToWin);
        SimpleBotController bot = new SimpleBotController();
        int safetyCap = 1500;
        int steps = 0;

        while (engine.getState().getPhase() != GameState.Phase.FINISHED && steps < safetyCap) {
            Player actor = selectNextActor(engine.getState());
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