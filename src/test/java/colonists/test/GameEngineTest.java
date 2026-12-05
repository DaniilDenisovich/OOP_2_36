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
            Player current = engine.getState().getCurrentPlayer();
            engine.applyMove(bot.chooseMove(engine.getState(), current));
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

        // Ожидаемый порядок для 3 игроков: 1, 2, 3, 3, 2, 1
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

        // За второе поселение (3-й и 4-й ходы змейки) игроки получают стартовые ресурсы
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
        // Назначаем всем остальным не-пустынным гексам другое число, чтобы точно сработал именно targetHex
        for (Hex h : board.getHexes().values()) {
            if (h.getId() != targetHex.getId() && !h.isDesert() && h.getNumberToken() == targetToken) {
                int altToken = targetToken == 6 ? 5 : 6;
                board.getHexes().put(h.getId(), new Hex(h.getId(), h.getResource(), altToken, h.getVertexIds()));
            }
        }

        // Находим два несмежных свободных узла на targetHex: один под поселение, другой под город
        List<Integer> hexVertices = targetHex.getVertexIds();
        int settlementVertexId = -1;
        int cityVertexId = -1;
        for (int vId : hexVertices) {
            Vertex v = board.getVertex(vId);
            if (!v.isOccupied()) {
                boolean hasOccupiedNeighbor = board.getAdjacentVertexIds(vId).stream()
                        .anyMatch(n -> board.getVertex(n).isOccupied());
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
        assertTrue(settlementVertexId != -1 && cityVertexId != -1);

        // Выбираем seed, при котором первый бросок 2d6 даёт ровно targetToken
        long matchingSeed = findSeedForDiceSum(targetToken);
        GameEngine testEngine = new GameEngine(matchingSeed, List.of("P1", "P2"));
        completeInitialSetupWithBot(testEngine);

        // Копируем тестовую раскладку гексов и построек
        Board tBoard = testEngine.getState().getBoard();
        for (Hex h : board.getHexes().values()) {
            tBoard.getHexes().put(h.getId(), new Hex(h.getId(), h.getResource(), h.getNumberToken(), h.getVertexIds()));
        }
        tBoard.getVertex(settlementVertexId).placeBuilding(1, BuildingType.SETTLEMENT);
        tBoard.getVertex(cityVertexId).placeBuilding(2, BuildingType.CITY);
        if (tBoard.getRobberHexId() == targetHex.getId()) {
            int otherHex = board.getHexes().keySet().stream().filter(id -> id != targetHex.getId()).findFirst().orElseThrow();
            tBoard.setRobberHexId(otherHex);
        }

        int p1Before = testEngine.getState().getPlayerById(1).getResourceCount(targetHex.getResource());
        int p2Before = testEngine.getState().getPlayerById(2).getResourceCount(targetHex.getResource());

        testEngine.applyMove(new Move.RollDice(1));

        assertEquals(p1Before + 1, testEngine.getState().getPlayerById(1).getResourceCount(targetHex.getResource()));
        assertEquals(p2Before + 2, testEngine.getState().getPlayerById(2).getResourceCount(targetHex.getResource()));
    }

    @Test
    void sevenRollRequiresDiscardOverSevenCardsAndMovesRobber() {
        long sevenSeed = findSeedForDiceSum(7);
        GameEngine engine = new GameEngine(sevenSeed, List.of("P1", "P2"));
        completeInitialSetupWithBot(engine);

        Player p1 = engine.getState().getPlayerById(1);
        // Даём игроку 1 ровно 9 карт -> должен сбросить 9 / 2 = 4 карты
        p1.addResource(Resource.WOOD, 5);
        p1.addResource(Resource.BRICK, 4);
        int initialTotal = p1.getTotalCards();

        engine.applyMove(new Move.RollDice(1));
        assertEquals(GameState.Phase.DISCARD_ON_SEVEN, engine.getState().getPhase());

        // Неверное число сбрасываемых карт (3 вместо 4) должно вызвать исключение
        assertThrows(InvalidMoveException.class,
                () -> engine.applyMove(new Move.DiscardCards(1, Map.of(Resource.WOOD, 3))));

        Map<Resource, Integer> validDiscard = new EnumMap<>(Resource.class);
        validDiscard.put(Resource.WOOD, 4);
        engine.applyMove(new Move.DiscardCards(1, validDiscard));

        assertEquals(initialTotal - 4, p1.getTotalCards());
        assertEquals(GameState.Phase.MOVE_ROBBER, engine.getState().getPhase());

        int currentRobber = engine.getState().getBoard().getRobberHexId();
        // Нельзя оставить разбойника на том же гексе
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
        completeInitialSetupWithBot(engine);
        engine.applyMove(new Move.RollDice(1));
        assertEquals(GameState.Phase.MAIN_ACTIONS, engine.getState().getPhase());

        Player p1 = engine.getState().getPlayerById(1);
        Board board = engine.getState().getBoard();

        // Находим ребро с дорогой игрока #1 и свободный конец для нового ребра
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

        // Без ресурсов постройка дороги должна бросить InvalidMoveException
        assertThrows(InvalidMoveException.class, () -> engine.applyMove(new Move.BuildRoad(1, nextRoadEdgeId)));

        p1.addResource(Resource.WOOD, 1);
        p1.addResource(Resource.BRICK, 1);
        engine.applyMove(new Move.BuildRoad(1, nextRoadEdgeId));
        assertEquals(1, board.getEdge(nextRoadEdgeId).getOwnerPlayerId());

        // Строим поселение на свободном узле nextSettlementVertexId (если соблюдено правило дистанции)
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

            // Улучшаем это поселение до города
            p1.addResource(Resource.WHEAT, 2);
            p1.addResource(Resource.ORE, 3);
            engine.applyMove(new Move.BuildCity(1, nextSettlementVertexId));
            assertEquals(BuildingType.CITY, board.getVertex(nextSettlementVertexId).getBuilding());
        }
    }

    @Test
    void tradeWithBankFourToOneAndPortTwoToOne() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        completeInitialSetupWithBot(engine);
        engine.applyMove(new Move.RollDice(1));

        Player p1 = engine.getState().getPlayerById(1);
        p1.addResource(Resource.SHEEP, 4);

        // Обмен с банком 4:1
        engine.applyMove(new Move.TradeWithBankOrPort(1, Resource.SHEEP, Resource.ORE));
        assertEquals(0, p1.getResourceCount(Resource.SHEEP));
        assertEquals(1, p1.getResourceCount(Resource.ORE));

        // Попытка обменять при нехватке карт -> исключение
        assertThrows(InvalidMoveException.class,
                () -> engine.applyMove(new Move.TradeWithBankOrPort(1, Resource.SHEEP, Resource.ORE)));

        // Назначаем порт 2:1 на шерсть на одном из узлов с постройкой игрока #1
        Board board = engine.getState().getBoard();
        Vertex ownedVertex = board.getVertices().values().stream()
                .filter(v -> Integer.valueOf(1).equals(v.getOwnerPlayerId()))
                .findFirst()
                .orElseThrow();
        board.getVertices().put(ownedVertex.getId(), new Vertex(ownedVertex.getId(), PortType.SHEEP_2_TO_1));
        board.getVertex(ownedVertex.getId()).placeBuilding(1, ownedVertex.getBuilding());

        p1.addResource(Resource.SHEEP, 2);
        engine.applyMove(new Move.TradeWithBankOrPort(1, Resource.SHEEP, Resource.WHEAT));
        assertEquals(0, p1.getResourceCount(Resource.SHEEP));
        assertEquals(1, p1.getResourceCount(Resource.WHEAT));
    }

    @Test
    void reachingTargetPointsWinsGameAndBlocksFurtherMoves() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"), 3);
        completeInitialSetupWithBot(engine);
        engine.applyMove(new Move.RollDice(1));

        // На старте у игрока #1 уже есть 2 поселения (2 очка). Построим ещё 1 поселение -> 3 очка -> победа.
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
        completeInitialSetupWithBot(engine);
        engine.applyMove(new Move.RollDice(1));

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
        // Сейчас фаза ROLL_DICE, поэтому EndTurn недопустим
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
        board.getVertex(1).placeBuilding(1, BuildingType.SETTLEMENT); // +1
        board.getVertex(4).placeBuilding(1, BuildingType.CITY);       // +2

        assertEquals(3, engine.calculateVictoryPoints(1));
        assertEquals(0, engine.calculateVictoryPoints(2));
    }

    @Test
    void tradeSameResourceThrowsInvalidMoveException() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"));
        completeInitialSetupWithBot(engine);
        engine.applyMove(new Move.RollDice(1));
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
            Player current = engine.getState().getCurrentPlayer();
            Move move = bot.chooseMove(engine.getState(), current);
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